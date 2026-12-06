package com.insure.platform.config.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.insure.platform.common.BizException;
import com.insure.platform.common.ErrorCode;
import com.insure.platform.common.ProductMetaConfig;
import com.insure.platform.config.api.ConfigSource;
import com.insure.platform.config.cache.ProductConfigChanged;
import com.insure.platform.config.cache.RedisConfigCache;
import com.insure.platform.config.persistence.ProductConfigMapper;
import com.insure.platform.config.persistence.ProductConfigRow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductConfigServiceTest {
    // 只替换数据库、Redis 和事件出口，在真实服务上检查版本变化、缓存来源与回退结果。
    private static final String CODE = "MED";
    private static final String VALID = """
            {"productCode":"MED","productName":"医疗险","version":1,
             "uiFields":[{"fieldKey":"age","componentType":"NUMBER","terminals":["H5"]}],
             "rateConfig":{"formula":"base","defaultRate":0.6},"futureField":"ignored"}
            """;
    @Mock ProductConfigMapper mapper;
    @Mock RedisConfigCache redis;
    @Mock ApplicationEventPublisher events;
    private final ObjectMapper json = new ObjectMapper();
    private final ConfigSanitizer sanitizer = new ConfigSanitizer();

    private ProductVersionService versionService() {
        return new ProductVersionService(mapper, json, sanitizer, events);
    }

    private ActiveConfigService reader() {
        return new ActiveConfigService(mapper, redis, json, sanitizer);
    }

    private static ProductConfigRow row(String value, int version, String status) {
        var row = new ProductConfigRow();
        row.setProductCode(CODE);
        row.setProductName("医疗险");
        row.setConfigJson(value);
        row.setVersion(version);
        row.setStatus(status);
        return row;
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"productCode\":\"MED\",\"uiFields\":[]}",
            "{\"productCode\":\"MED\",\"uiFields\":[{\"fieldKey\":\"age\"}]}"})
    void rejectsInvalidPublishBeforeTakingLock(String value) throws Exception {
        var config = json.readValue(value, ProductMetaConfig.class);
        assertThatThrownBy(() -> versionService().publish(config)).isInstanceOfSatisfying(BizException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_CONFIG));
        verifyNoInteractions(mapper, events);
    }

    @Test
    void publishAssignsVersionFromHistoryAndReplacesActiveRow() throws Exception {
        when(mapper.maxVersion(CODE)).thenReturn(6);
        when(mapper.findVersion(CODE, 7)).thenReturn(row(null, 7, "PUBLISHED"));
        var result = versionService().publish(json.readValue(VALID, ProductMetaConfig.class));
        assertThat(result.version()).isEqualTo(7);
        var stored = ArgumentCaptor.forClass(ProductConfigRow.class);
        var order = inOrder(mapper, events);
        order.verify(mapper).lockProduct(CODE);
        order.verify(mapper).maxVersion(CODE);
        order.verify(mapper).archiveActive(CODE);
        order.verify(mapper).insert(stored.capture());
        order.verify(events).publishEvent(new ProductConfigChanged(CODE));
        assertThat(stored.getValue().getStatus()).isEqualTo("PUBLISHED");
        assertThat(json.readTree(stored.getValue().getConfigJson()).get("version").intValue()).isEqualTo(7);
    }

    @Test
    void rollbackValidatesHistoricalContentAndReactivatesOriginalVersion() {
        when(mapper.findVersion(CODE, 1)).thenReturn(row(VALID, 1, "ARCHIVED"), row(VALID, 1, "PUBLISHED"));
        var result = versionService().rollback(CODE, 1);
        assertThat(result.status()).isEqualTo("PUBLISHED");
        assertThat(result.version()).isOne();
        var order = inOrder(mapper, events);
        order.verify(mapper).lockProduct(CODE);
        order.verify(mapper).archiveActive(CODE);
        order.verify(mapper).activate(CODE, 1);
        order.verify(events).publishEvent(new ProductConfigChanged(CODE));
        verify(mapper, never()).insert(any(ProductConfigRow.class));
    }

    @Test
    void rollbackOfDamagedRowPreservesCurrentVersion() {
        when(mapper.findVersion(CODE, 1)).thenReturn(row("invalid", 1, "ARCHIVED"));
        assertThatThrownBy(() -> versionService().rollback(CODE, 1)).isInstanceOf(BizException.class);
        verify(mapper, never()).archiveActive(anyString());
        verifyNoInteractions(events);
    }

    @Test
    void databaseReadWarmsBothCachesAndNextReadHitsL1() {
        when(redis.beginFill(CODE)).thenReturn("ticket");
        when(mapper.findActive(CODE)).thenReturn(row(VALID, 1, "PUBLISHED"));
        var service = reader();
        assertThat(service.active(CODE).source()).isEqualTo(ConfigSource.DB);
        assertThat(service.active(CODE).source()).isEqualTo(ConfigSource.L1_CAFFEINE);
        verify(redis).fill(eq(CODE), eq("ticket"), anyString(), eq(false));
        verify(mapper).findActive(CODE);
        verify(redis).get(CODE);
    }

    @Test
    void corruptRedisReadUsesLastValidConfigAfterLocalEviction() {
        // 两次读之间只清 L1，模拟收到失效广播后，节点仍保有上一次合法配置的场景。
        when(redis.get(CODE)).thenReturn(VALID, "{corrupt");
        var service = reader();
        var valid = service.active(CODE);
        assertThat(valid.source()).isEqualTo(ConfigSource.L2_REDIS);
        service.invalidate(CODE);
        var fallback = service.active(CODE);
        assertThat(fallback.source()).isEqualTo(ConfigSource.FALLBACK_SNAPSHOT);
        assertThat(fallback.config()).isEqualTo(valid.config());
        verifyNoInteractions(mapper);
    }

    @Test
    void invalidDatabaseRowWithoutSnapshotReturnsStructuredError() {
        when(mapper.findActive(CODE)).thenReturn(row("{}", 1, "PUBLISHED"));
        assertThatThrownBy(() -> reader().active(CODE)).isInstanceOfSatisfying(BizException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.CONFIG_UNAVAILABLE));
    }

    @Test
    void missingOptionalFieldsUseDefaults() {
        String incomplete = VALID.replace(",\"terminals\":[\"H5\"]", "").replace(",\"defaultRate\":0.6", "");
        when(redis.get(CODE)).thenReturn(incomplete);
        var result = reader().active(CODE);
        assertThat(result.source()).isEqualTo(ConfigSource.FALLBACK_DEFAULT);
        assertThat(result.config().uiFields().getFirst().terminals()).containsExactly("APP", "H5", "MINI");
        assertThat(result.config().rateConfig().defaultRate()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void negativeCacheHitSkipsDatabase() {
        when(redis.get(CODE)).thenReturn(RedisConfigCache.MISSING);
        assertThatThrownBy(() -> reader().active(CODE)).isInstanceOfSatisfying(BizException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.PRODUCT_NOT_FOUND));
        verifyNoInteractions(mapper);
    }
}
