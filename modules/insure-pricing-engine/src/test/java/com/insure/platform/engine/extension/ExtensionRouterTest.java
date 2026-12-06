package com.insure.platform.engine.extension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.model.InsureQuoteRequest;
import com.insure.platform.common.spi.ProductExt;
import com.insure.platform.common.model.ProductMetaConfig;
import com.insure.platform.common.spi.UiFieldExtPoint;
import com.insure.platform.common.spi.ValidateExtPoint;
import com.insure.platform.engine.flow.FormFlow;
import com.insure.platform.common.spi.ProductConfigProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExtensionRouterTest {
    private final ExtensionRouter router = new ExtensionRouter(List.of(), List.of(new HighRiskJobCheck(), new MinorAmountLimit()),
            List.of(new FamilyDiscount()));

    private InsureContext context(int age, String amount, Map<String, Object> ext, List<String> hooks) {
        var config = new ProductMetaConfig("ACC", "意外险", 2, List.of(), List.of(), null, Map.of(), hooks);
        var request = new InsureQuoteRequest("ACC", "APP", age, null, new BigDecimal(amount), false, null, ext);
        return new InsureContext(config, request);
    }

    @Test
    void dispatchesAccordingToConfigurationAndSkipsUndeclaredHooks() {
        var standard = context(30, "1000000", Map.of("occupationClass", 6), List.of());
        router.validate(standard);
        assertThat(standard.appliedHooks()).isEmpty();
        var special = context(30, "1000000", Map.of("occupationClass", 4), List.of("MINOR_AMOUNT_LIMIT", "HIGH_RISK_JOB_CHECK"));
        router.validate(special);
        assertThat(special.appliedHooks()).containsExactly("MINOR_AMOUNT_LIMIT", "HIGH_RISK_JOB_CHECK");
        var highRisk = context(30, "1000000", Map.of("occupationClass", 5), List.of("HIGH_RISK_JOB_CHECK"));
        assertThatThrownBy(() -> router.validate(highRisk)).isInstanceOfSatisfying(BizException.class, e -> {
            assertThat(e.errorCode()).isEqualTo(ErrorCode.UNDERWRITING_DECLINED);
            assertThat(e.getMessage()).contains("HIGH_RISK_JOB_CHECK");
        });
    }

    @ParameterizedTest
    @CsvSource({"9,200000,true", "9,200000.01,false", "10,500000,true", "10,500000.01,false",
            "17,500000,true", "17,500000.01,false", "18,1000000,true"})
    void minorLimitsUseAgeBandsAndInclusiveAmountCeilings(int age, String amount, boolean accepted) {
        var ctx = context(age, amount, Map.of(), List.of("MINOR_AMOUNT_LIMIT"));
        if (accepted) {
            router.validate(ctx);
            assertThat(ctx.appliedHooks()).containsExactly("MINOR_AMOUNT_LIMIT");
        } else {
            assertThatThrownBy(() -> router.validate(ctx)).isInstanceOf(BizException.class).hasMessageContaining("MINOR_AMOUNT_LIMIT");
        }
    }

    @Test
    void familyDiscountRoundsAndItemizesOnlyEligibleHouseholds() {
        var single = context(30, "100000", Map.of("familyCount", 1), List.of("FAMILY_DISCOUNT_EXT"));
        single.setFinalPremium(new BigDecimal("100.05"));
        router.adjustRate(single);
        assertThat(single.finalPremium()).isEqualByComparingTo("100.05");
        assertThat(single.discounts()).isEmpty();
        var family = context(30, "100000", Map.of("familyCount", 2), List.of("FAMILY_DISCOUNT_EXT"));
        family.setFinalPremium(new BigDecimal("100.05"));
        router.adjustRate(family);
        assertThat(family.finalPremium()).isEqualTo(new BigDecimal("90.05"));
        assertThat(family.discounts()).containsExactly(new InsureContext.Discount("FAMILY_DISCOUNT_EXT",
                new BigDecimal("0.90"), new BigDecimal("10.00")));
    }

    @Test
    void invalidExtensionValuesAndUnknownHooksAreBusinessErrors() {
        var fractional = context(30, "100000", Map.of("occupationClass", 2.5), List.of("HIGH_RISK_JOB_CHECK"));
        assertThatThrownBy(() -> router.validate(fractional)).isInstanceOf(BizException.class).hasMessageContaining("occupationClass");
        var unknown = context(30, "100000", Map.of(), List.of("MISSING_HOOK"));
        assertThatThrownBy(() -> router.applyForm(unknown, new ArrayList<>())).isInstanceOf(BizException.class).hasMessageContaining("MISSING_HOOK");
        var repeated = context(30, "100000", Map.of(), List.of("MINOR_AMOUNT_LIMIT", "MINOR_AMOUNT_LIMIT"));
        assertThatThrownBy(() -> router.validate(repeated)).isInstanceOf(BizException.class).hasMessageContaining("重复");
    }

    @ProductExt(extCode = "DISPLAY", priority = 20)
    static class AddLast implements UiFieldExtPoint {
        public void apply(InsureContext ctx, List<ProductMetaConfig.UiField> fields) { fields.add(field("last", "APP")); }
    }

    @ProductExt(extCode = "DISPLAY", priority = 10)
    static class AddFirst implements UiFieldExtPoint {
        public void apply(InsureContext ctx, List<ProductMetaConfig.UiField> fields) { fields.add(field("first", "APP")); }
    }

    private static ProductMetaConfig.UiField field(String key, String terminal) {
        return new ProductMetaConfig.UiField(key, key, ProductMetaConfig.ComponentType.INPUT, false, List.of(terminal));
    }

    @Test
    void formsFilterTerminalAndApplyPrioritiesWithoutChangingSharedConfig() {
        var routerWithUi = new ExtensionRouter(List.of(new AddLast(), new AddFirst()), List.<ValidateExtPoint>of(new HighRiskJobCheck()), List.of());
        var original = List.of(field("forApp", "APP"), field("forH5", "H5"));
        var hooks = List.of("HIGH_RISK_JOB_CHECK", "DISPLAY");
        var config = new ProductMetaConfig("ACC", "意外险", 2, original, List.of(), null, Map.of(), hooks);
        var forms = new FormFlow(code -> new ProductConfigProvider.Loaded(config, "DB"), routerWithUi);
        var request = new InsureQuoteRequest("ACC", "APP", null, null, null, null, null, Map.of());
        var form = forms.execute(request);
        assertThat(form.uiFields()).extracting(ProductMetaConfig.UiField::fieldKey).containsExactly("forApp", "first", "last");
        assertThat(config.uiFields()).hasSize(2);
        assertThat(form.customExtHooks()).isEqualTo(hooks);
        assertThat(form.appliedHooks()).containsExactly("DISPLAY");
        assertThat(form.configSource()).isEqualTo("DB");
    }
}
