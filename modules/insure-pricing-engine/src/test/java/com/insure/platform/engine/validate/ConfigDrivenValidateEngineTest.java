package com.insure.platform.engine.validate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.model.InsureQuoteRequest;
import com.insure.platform.common.model.ProductMetaConfig;
import com.insure.platform.common.model.ProductMetaConfig.Validator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConfigDrivenValidateEngineTest {
    private final ConfigDrivenValidateEngine engine = new ConfigDrivenValidateEngine(List.of(
            new RequiredValidator(), new RangeValidator(), new EnumInValidator(), new RegexValidator(), new IdCardFormatValidator()));

    private InsureContext context(List<Validator> rules) {
        var config = new ProductMetaConfig("MED", "医疗险", 1, List.of(), rules, null, Map.of(), List.of());
        var request = new InsureQuoteRequest("MED", "APP", 60, null, new BigDecimal("1000000.00"), false,
                "11010519491231002X", Map.of("planCode", "AB12", "insuredAge", 500));
        return new InsureContext(config, request);
    }

    @Test
    void usesConfiguredOrderIncludingNumericEqualityAndStrongFields() {
        var ctx = context(List.of(
                rule("insuredAge", "RANGE", Map.of("min", 0, "max", 60)),
                rule("hasSocialSecurity", "REQUIRED", Map.of()),
                rule("coverageAmount", "ENUM_IN", Map.of("allowed", List.of(1000000))),
                rule("planCode", "REGEX", Map.of("pattern", "[A-Z]{2}[0-9]{2}")),
                rule("idCard", "ID_CARD_FORMAT", Map.of())));
        engine.validate(ctx);
        assertThat(ctx.executedValidators()).containsExactly("insuredAge:RANGE", "hasSocialSecurity:REQUIRED",
                "coverageAmount:ENUM_IN", "planCode:REGEX", "idCard:ID_CARD_FORMAT");
    }

    @Test
    void failedRulesReturnTheConfiguredMessage() {
        for (Validator invalid : List.of(
                rule("insuredGender", "REQUIRED", Map.of()),
                rule("insuredAge", "RANGE", Map.of("max", 59)),
                rule("planCode", "REGEX", Map.of("pattern", "[0-9]+")),
                rule("coverageAmount", "ENUM_IN", Map.of("allowed", List.of(2000000))),
                rule("planCode", "ID_CARD_FORMAT", Map.of()))) {
            assertThatThrownBy(() -> engine.validate(context(List.of(invalid)))).isInstanceOfSatisfying(BizException.class, e -> {
                assertThat(e.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                assertThat(e.getMessage()).isEqualTo("配置中的提示");
            });
        }
    }

    @Test
    void requiredRejectsWhitespaceAndRangeIncludesBothBounds() {
        assertThatThrownBy(() -> new RequiredValidator().validate("name", "   ", Map.of(), "必填"))
                .isInstanceOf(BizException.class).hasMessage("必填");
        var range = new RangeValidator();
        range.validate("age", 0, Map.of("min", 0, "max", 60), null);
        range.validate("age", "60", Map.of("min", 0, "max", 60), null);
        assertThatThrownBy(() -> range.validate("age", "文本", Map.of("min", 0), "年龄非法"))
                .isInstanceOf(BizException.class).hasMessage("年龄非法");
    }

    @Test
    void idChecksCalendarAndWeightedCheckDigit() {
        var validator = new IdCardFormatValidator();
        validator.validate("id", "11010519491231002x", Map.of(), null);
        assertThatThrownBy(() -> validator.validate("id", "110105194912310020", Map.of(), "身份证号无效"))
                .isInstanceOf(BizException.class).hasMessage("身份证号无效");
        assertThatThrownBy(() -> validator.validate("id", "110105194902310020", Map.of(), "身份证号无效"))
                .isInstanceOf(BizException.class).hasMessage("身份证号无效");
    }

    @Test
    void rejectsUnknownAndMalformedConfigurationWithBusinessErrors() {
        for (Validator invalid : List.of(rule("planCode", "UNKNOWN", Map.of()), rule("planCode", "REGEX", Map.of("pattern", "[")),
                rule("insuredAge", "RANGE", Map.of("min", "bad")), rule("insuredAge", "RANGE", Map.of("min", 70, "max", 65)),
                rule("coverageAmount", "ENUM_IN", Map.of("allowed", "bad")))) {
            assertThatThrownBy(() -> engine.validate(context(List.of(invalid)))).isInstanceOfSatisfying(BizException.class,
                    e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.ENGINE_CONFIG_ERROR));
        }
        assertThatThrownBy(() -> engine.validate(context(List.of(rule("planCode", "UNSUPPORTED", Map.of())))))
                .hasMessageContaining("UNSUPPORTED");
    }

    private Validator rule(String field, String type, Map<String, Object> params) {
        return new Validator(field, type, params, "配置中的提示");
    }
}
