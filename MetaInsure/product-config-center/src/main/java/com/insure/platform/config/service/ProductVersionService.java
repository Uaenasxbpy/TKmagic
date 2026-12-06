package com.insure.platform.config.service;

import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.insure.platform.common.BizException;
import com.insure.platform.common.ErrorCode;
import com.insure.platform.common.ProductMetaConfig;
import com.insure.platform.config.api.VersionInfo;
import com.insure.platform.config.cache.ProductConfigChanged;
import com.insure.platform.config.persistence.ProductConfigMapper;
import com.insure.platform.config.persistence.ProductConfigRow;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 按产品串行发布和回滚。状态变更与新版本落库使用同一事务，缓存失效由提交后监听器处理。 */
@Service
public class ProductVersionService {
    private final ProductConfigMapper mapper;
    private final ObjectMapper json;
    private final ConfigSanitizer sanitizer;
    private final ApplicationEventPublisher events;

    public ProductVersionService(ProductConfigMapper mapper, ObjectMapper json, ConfigSanitizer sanitizer,
                                 ApplicationEventPublisher events) {
        this.mapper = mapper;
        this.json = json;
        this.sanitizer = sanitizer;
        this.events = events;
    }

    @Transactional
    public VersionInfo publish(ProductMetaConfig config) {
        sanitizer.validate(config);
        String code = config.productCode();
        mapper.lockProduct(code);
        int version = Math.addExact(mapper.maxVersion(code), 1);
        ProductMetaConfig next = config.withVersion(version);
        ProductConfigRow row = new ProductConfigRow();
        row.setProductCode(code);
        row.setProductName(config.productName() == null ? code : config.productName());
        row.setVersion(version);
        row.setStatus("PUBLISHED");
        try {
            row.setConfigJson(json.writeValueAsString(next));
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.INVALID_CONFIG, "配置无法序列化");
        }
        mapper.archiveActive(code);
        mapper.insert(row);
        VersionInfo info = VersionInfo.from(mapper.findVersion(code, version));
        events.publishEvent(new ProductConfigChanged(code));
        return info;
    }

    @Transactional
    public VersionInfo rollback(String code, int version) {
        sanitizer.validateCode(code);
        if (version < 1) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "targetVersion 必须为正整数");
        }
        mapper.lockProduct(code);
        ProductConfigRow row = mapper.findVersion(code, version);
        if (row == null) {
            throw new BizException(ErrorCode.VERSION_NOT_FOUND, "指定的产品版本不存在");
        }
        // 历史记录可能被其他工具修改，先验证目标内容，再归档当前版本。
        try {
            ProductMetaConfig config = json.readValue(row.getConfigJson(), ProductMetaConfig.class);
            sanitizer.validate(config);
            if (!code.equals(config.productCode()) || !Integer.valueOf(version).equals(config.version())) {
                throw new BizException(ErrorCode.INVALID_CONFIG, "历史配置编码或版本与记录不一致");
            }
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new BizException(ErrorCode.INVALID_CONFIG, "历史配置 JSON 无法解析");
        }
        if (!"PUBLISHED".equals(row.getStatus())) {
            mapper.archiveActive(code);
            mapper.activate(code, version);
            row = mapper.findVersion(code, version);
        }
        events.publishEvent(new ProductConfigChanged(code));
        return VersionInfo.from(row);
    }

    public List<VersionInfo> versions(String code) {
        sanitizer.validateCode(code);
        return mapper.listVersions(code);
    }
}
