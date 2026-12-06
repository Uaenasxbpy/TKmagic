package com.insure.platform.engine.flow;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.model.InsureQuoteRequest;
import com.insure.platform.common.spi.ProductConfigProvider;

/** 一次请求只装载一次生效配置，保证表单或试算的每一步都使用同一版本。 */
public abstract class InsureFlowTemplate<R> {
    private final ProductConfigProvider configs;

    protected InsureFlowTemplate(ProductConfigProvider configs) {
        this.configs = configs;
    }

    public final R execute(InsureQuoteRequest request) {
        if (request == null || request.productCode() == null || request.productCode().isBlank()) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "productCode 不能为空");
        }
        return execute(request, configs.load(request.productCode()));
    }

    /** 下单流程持有已加载的版本，重算保费和生成下游快照复用同一份配置。 */
    public final R execute(InsureQuoteRequest request, ProductConfigProvider.Loaded active) {
        return process(new InsureContext(active.config(), request), active.source());
    }

    protected abstract R process(InsureContext context, String configSource);
}
