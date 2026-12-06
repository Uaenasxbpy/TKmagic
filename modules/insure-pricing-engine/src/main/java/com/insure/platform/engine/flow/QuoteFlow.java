package com.insure.platform.engine.flow;

import java.math.BigDecimal;
import java.util.List;

import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.spi.ProductConfigProvider;
import com.insure.platform.common.web.TraceIdFilter;
import com.insure.platform.engine.extension.ExtensionRouter;
import com.insure.platform.engine.rate.RateCalculateEngine;
import com.insure.platform.engine.validate.ConfigDrivenValidateEngine;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

@Service
public class QuoteFlow extends InsureFlowTemplate<QuoteFlow.Result> {
    public record Result(String productCode, int configVersion, String configSource, BigDecimal baseRate,
                         BigDecimal rawPremium, BigDecimal finalPremium, List<String> executedValidators,
                         List<String> appliedHooks, List<InsureContext.Discount> discounts,
                         boolean rateDegraded, String traceId) {}

    private final ConfigDrivenValidateEngine validators;
    private final ExtensionRouter extensions;
    private final RateCalculateEngine rates;

    public QuoteFlow(ProductConfigProvider configs, ConfigDrivenValidateEngine validators,
                     ExtensionRouter extensions, RateCalculateEngine rates) {
        super(configs);
        this.validators = validators;
        this.extensions = extensions;
        this.rates = rates;
    }

    /** 通用规则、特品核验、基础算费、费率微调依次执行，拒保会在算费前结束请求。 */
    @Override
    protected Result process(InsureContext context, String configSource) {
        validators.validate(context);
        extensions.validate(context);
        rates.calculate(context);
        extensions.adjustRate(context);
        return new Result(context.config().productCode(), context.config().version(), configSource, context.baseRate(),
                context.rawPremium(), context.finalPremium(), List.copyOf(context.executedValidators()),
                List.copyOf(context.appliedHooks()), List.copyOf(context.discounts()), context.rateDegraded(),
                MDC.get(TraceIdFilter.MDC_KEY));
    }
}
