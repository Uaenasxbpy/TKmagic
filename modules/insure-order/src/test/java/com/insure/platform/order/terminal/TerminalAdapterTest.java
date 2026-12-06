package com.insure.platform.order.terminal;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.model.InsureQuoteRequest;
import com.insure.platform.common.model.ProductMetaConfig;
import com.insure.platform.common.model.ProductMetaConfig.UiField;
import com.insure.platform.common.spi.ProductConfigProvider;
import com.insure.platform.engine.extension.ExtensionRouter;
import com.insure.platform.engine.flow.FormFlow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

class TerminalAdapterTest {
    private final ObjectMapper json = new ObjectMapper();
    private final OrderMapper mapper = Mappers.getMapper(OrderMapper.class);

    @ParameterizedTest
    @CsvSource({"APP,native-,false", "H5,html-,false", "MINI_APP,wx-,true", "WECHAT_OFFICIAL,wechat-,true"})
    void filtersFieldsThenAddsPlatformPresentation(String terminal, String prefix, boolean hasHint) {
        var fields = List.of(
                new UiField("age", "被保险人年龄", ProductMetaConfig.ComponentType.NUMBER, true, null),
                new UiField("miniOnly", "小程序字段", ProductMetaConfig.ComponentType.INPUT, false, List.of("MINI")));
        var config = new ProductMetaConfig("A", "标品", 3, fields, List.of(), null, Map.of(), List.of());
        var flow = new FormFlow(code -> new ProductConfigProvider.Loaded(config, "DB"),
                new ExtensionRouter(List.of(), List.of(), List.of()));
        var request = new InsureQuoteRequest("A", terminal, null, null, null, null, null, Map.of());
        var result = new FourTerminalFormPresenter().present(flow.execute(request));
        assertThat(result.uiFields()).hasSize(terminal.equals("MINI_APP") ? 2 : 1);
        assertThat(result.uiFields().getFirst().componentId()).isEqualTo(prefix + "number");
        assertThat(result.uiFields().getFirst().displayLabel()).isEqualTo(hasHint ? "被保人年龄" : "被保险人年龄");
        assertThat(result.authorizationHint() != null).isEqualTo(hasHint);
        assertThat(result.amountUnit()).isEqualTo("元");
        assertThat(result.dateFormat()).isEqualTo("yyyy-MM-dd");
        assertThat(config.uiFields()).hasSize(2);
    }

    @Test
    void fourGeneratedMappingsUnderstandBothStandardFieldsAndTerminalAliases() {
        var app = TerminalAdapter.APP.read(json, json.createObjectNode().put("accountUserId", "u"), mapper);
        var h5 = TerminalAdapter.H5.read(json, json.createObjectNode().put("insuredFullName", "测试"), mapper);
        var mini = TerminalAdapter.MINI_APP.read(json, json.createObjectNode().put("coverageFen", 12345), mapper);
        var official = TerminalAdapter.WECHAT_OFFICIAL.read(json, json.createObjectNode().put("insuredDocumentNo", "doc"), mapper);
        var standard = TerminalAdapter.H5.read(json, json.createObjectNode().put("coverage_amount", 1000)
                .put("userId", "web"), mapper);
        assertThat(app.userId()).isEqualTo("u");
        assertThat(h5.insuredName()).isEqualTo("测试");
        assertThat(mini.coverageAmount()).isEqualByComparingTo("123.45");
        assertThat(official.idCard()).isEqualTo("doc");
        assertThat(standard.userId()).isEqualTo("web");
        assertThat(standard.coverageAmount()).isEqualByComparingTo("1000");
    }

    @Test
    void rejectsConflictingSourcesAndFractionalCents() {
        assertThat(TerminalAdapter.resolve("mini", "MINI_APP")).isEqualTo(TerminalAdapter.MINI_APP);
        assertThatThrownBy(() -> TerminalAdapter.resolve("APP", "H5")).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> TerminalAdapter.MINI_APP.read(json, json.createObjectNode()
                .put("coverageFen", 10).put("coverageAmount", 99), mapper)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> TerminalAdapter.MINI_APP.read(json, json.createObjectNode()
                .put("coverageFen", 10.5), mapper)).isInstanceOf(BizException.class);
    }
}
