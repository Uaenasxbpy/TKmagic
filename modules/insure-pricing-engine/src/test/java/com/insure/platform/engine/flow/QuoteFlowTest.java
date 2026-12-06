package com.insure.platform.engine.flow;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.model.InsureQuoteRequest;
import com.insure.platform.common.spi.ProductConfigProvider;
import com.insure.platform.common.model.ProductMetaConfig;
import com.insure.platform.engine.extension.ExtensionRouter;
import com.insure.platform.engine.extension.FamilyDiscount;
import com.insure.platform.engine.extension.HighRiskJobCheck;
import com.insure.platform.engine.rate.RateCalculateEngine;
import com.insure.platform.engine.validate.ConfigDrivenValidateEngine;
import com.insure.platform.engine.validate.RequiredValidator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class QuoteFlowTest {
    private final ProductConfigProvider configs = mock(ProductConfigProvider.class);
    private final RateCalculateEngine rates = mock(RateCalculateEngine.class);

    private QuoteFlow flow() {
        var rules = List.of(new ProductMetaConfig.Validator("insuredAge", "REQUIRED", Map.of(), "请填写年龄"));
        var config = new ProductMetaConfig("ACC", "意外险", 3, List.of(), rules, null, Map.of(),
                List.of("HIGH_RISK_JOB_CHECK", "FAMILY_DISCOUNT_EXT"));
        when(configs.load("ACC")).thenReturn(new ProductConfigProvider.Loaded(config, "L1_CAFFEINE"));
        return new QuoteFlow(configs, new ConfigDrivenValidateEngine(List.of(new RequiredValidator())),
                new ExtensionRouter(List.of(), List.of(new HighRiskJobCheck()), List.of(new FamilyDiscount())), rates);
    }

    @Test
    void quotesUsingOneConfigurationWithChecksBeforeRatingAndDiscountsAfterwards() {
        var flow = flow();
        doAnswer(call -> {
            InsureContext ctx = call.getArgument(0);
            assertThat(ctx.executedValidators()).containsExactly("insuredAge:REQUIRED");
            assertThat(ctx.appliedHooks()).containsExactly("HIGH_RISK_JOB_CHECK");
            ctx.setBaseRate(BigDecimal.TEN);
            ctx.setRawPremium(new BigDecimal("30.00"));
            ctx.setFinalPremium(ctx.rawPremium());
            return null;
        }).when(rates).calculate(any());
        var request = new InsureQuoteRequest("ACC", "APP", 30, null, new BigDecimal("300000"), false, null,
                Map.of("occupationClass", 2, "familyCount", 3));
        var result = flow.execute(request);
        verify(configs).load("ACC");
        assertThat(result.configVersion()).isEqualTo(3);
        assertThat(result.configSource()).isEqualTo("L1_CAFFEINE");
        assertThat(result.appliedHooks()).containsExactly("HIGH_RISK_JOB_CHECK", "FAMILY_DISCOUNT_EXT");
        assertThat(result.rawPremium()).isEqualTo(new BigDecimal("30.00"));
        assertThat(result.finalPremium()).isEqualTo(new BigDecimal("27.00"));
    }

    @Test
    void emptyStrongValueCannotBeSuppliedThroughExtensions() {
        var flow = flow();
        var request = new InsureQuoteRequest("ACC", "APP", null, null, new BigDecimal("300000"), false, null,
                Map.of("insuredAge", 30, "occupationClass", 2));
        assertThatThrownBy(() -> flow.execute(request)).isInstanceOf(BizException.class).hasMessage("请填写年龄");
        verifyNoInteractions(rates);
    }
}
