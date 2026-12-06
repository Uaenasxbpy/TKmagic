package com.insure.platform.engine.rate;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.model.InsureQuoteRequest;
import com.insure.platform.common.model.ProductMetaConfig;
import com.insure.platform.common.model.ProductMetaConfig.RateConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RateCalculateEngineTest {
    private static final Map<String, Object> TABLE = Map.of(
            "tableCode", "MED", "factorField", "insuredAge", "bands", List.of(
                    Map.of("min", 0, "max", 17, "key", "CHILD"),
                    Map.of("min", 18, "max", 60, "key", "ADULT")));
    private final RateFactorRepository factors = mock(RateFactorRepository.class);
    private final RateCalculateEngine engine = new RateCalculateEngine(factors);

    @Test
    void ageBandAndDecimalTernaryFormulaProduceTwoDigitPremium() {
        when(factors.find("MED", "ADULT")).thenReturn(Optional.of(new BigDecimal("220.000000")));
        var context = quote(TABLE, "baseRate * (hasSocialSecurity ? 1.0 : 1.8) * (coverageAmount / 1000000)",
                null, 18);
        engine.calculate(context);
        assertThat(context.baseRate()).isEqualByComparingTo("220");
        assertThat(context.rawPremium()).isEqualTo(new BigDecimal("396.00"));
        assertThat(context.finalPremium()).isEqualTo(context.rawPremium());
        assertThat(context.rateDegraded()).isFalse();
    }

    @Test
    void decimalHalfCentRoundsUpAndIntegerDivisionKeepsFraction() {
        when(factors.find("MED", "CHILD")).thenReturn(Optional.of(new BigDecimal("10")));
        var context = quote(TABLE, "baseRate * (1 / 2) + 0.005", null, 17);
        engine.calculate(context);
        assertThat(context.finalPremium()).isEqualTo(new BigDecimal("5.01"));
    }

    @Test
    void explicitPositiveRateOnlyAppliesWhenSelectedFactorIsMissing() {
        when(factors.find("MED", "ADULT")).thenReturn(Optional.empty());
        var context = quote(TABLE, "baseRate * 2", new BigDecimal("16.75"), 60);
        engine.calculate(context);
        assertThat(context.rateDegraded()).isTrue();
        assertThat(context.baseRate()).isEqualByComparingTo("16.75");
        assertThat(context.finalPremium()).isEqualTo(new BigDecimal("33.50"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "0.0000001"})
    void missingOrUnsafeDefaultNeverBecomesFreeCoverage(String fallback) {
        when(factors.find("MED", "ADULT")).thenReturn(Optional.empty());
        assertFailure(quote(TABLE, "baseRate", new BigDecimal(fallback), 30), ErrorCode.RATE_CALC_ERROR);
        assertFailure(quote(TABLE, "baseRate", null, 30), ErrorCode.RATE_CALC_ERROR);
    }

    @ParameterizedTest
    @ValueSource(strings = {"otherField + 1", "round(baseRate)", "baseRate + [1]", "baseRate / 0",
            "baseRate < 1", "-baseRate"})
    void invalidOrNonMonetaryFormulaDoesNotFallBackToDefault(String formula) {
        when(factors.find("MED", "ADULT")).thenReturn(Optional.of(BigDecimal.TEN));
        assertFailure(quote(TABLE, formula, BigDecimal.ONE, 30), ErrorCode.RATE_CALC_ERROR);
    }

    @Test
    void rejectsLegacyFactorMapOverlappingBandsAndFractionalEndpointsBeforeQuery() {
        assertFailure(quote(Map.of("oldFactor", 1), "baseRate", BigDecimal.ONE, 30), ErrorCode.ENGINE_CONFIG_ERROR);
        for (Object low : List.of(10, 17.5)) {
            var bands = List.of(Map.of("min", 0, "max", 17, "key", "A"), Map.of("min", low, "max", 40, "key", "B"));
            var table = Map.<String, Object>of("tableCode", "MED", "factorField", "insuredAge", "bands", bands);
            assertFailure(quote(table, "baseRate", BigDecimal.ONE, 30), ErrorCode.ENGINE_CONFIG_ERROR);
        }
        assertFailure(quote(TABLE, "baseRate", BigDecimal.ONE, 70), ErrorCode.RATE_CALC_ERROR);
        verifyNoInteractions(factors);
    }

    @Test
    void databaseFailureIsNeverPricedUsingDefault() {
        when(factors.find("MED", "ADULT")).thenThrow(new DataAccessResourceFailureException("database unavailable"));
        assertFailure(quote(TABLE, "baseRate", BigDecimal.ONE, 30), ErrorCode.RATE_CALC_ERROR);
    }

    private void assertFailure(InsureContext context, ErrorCode code) {
        assertThatExceptionOfType(BizException.class).isThrownBy(() -> engine.calculate(context))
                .satisfies(error -> assertThat(error.errorCode()).isEqualTo(code));
        assertThat(context.finalPremium()).isNull();
    }

    private InsureContext quote(Map<String, Object> table, String formula, BigDecimal fallback, int age) {
        var config = new ProductMetaConfig("MED", "医疗险", 1, List.of(), List.of(),
                new RateConfig(table, formula, fallback), Map.of(), List.of());
        var request = new InsureQuoteRequest("MED", "APP", age, null, new BigDecimal("1000000"), false,
                null, Map.of());
        return new InsureContext(config, request);
    }
}
