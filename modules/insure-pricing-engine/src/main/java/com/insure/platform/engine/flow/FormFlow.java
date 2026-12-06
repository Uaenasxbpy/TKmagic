package com.insure.platform.engine.flow;

import java.util.ArrayList;
import java.util.List;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.spi.ProductConfigProvider;
import com.insure.platform.common.model.ProductMetaConfig;
import com.insure.platform.common.model.ProductMetaConfig.UiField;
import com.insure.platform.common.model.ProductMetaConfig.Validator;
import com.insure.platform.common.web.TraceIdFilter;
import com.insure.platform.common.model.Terminal;
import com.insure.platform.engine.extension.ExtensionRouter;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

@Service
public class FormFlow extends InsureFlowTemplate<FormFlow.Result> {
    public record Result(String productCode, String productName, int configVersion, String configSource, String terminal,
                         List<UiField> uiFields, List<Validator> validators, List<String> appliedHooks,
                         List<String> customExtHooks, String traceId) {}

    private final ExtensionRouter extensions;

    public FormFlow(ProductConfigProvider configs, ExtensionRouter extensions) {
        super(configs);
        this.extensions = extensions;
    }

    @Override
    protected Result process(InsureContext context, String configSource) {
        ProductMetaConfig config = context.config();
        Terminal terminal = Terminal.resolve(null, context.request().terminal());
        List<UiField> fields = new ArrayList<>();
        // 在请求级副本上裁剪并执行扩展，避免 UI 调整改动配置中心缓存的共享列表。
        for (UiField field : config.uiFields()) {
            if (field == null) {
                throw new BizException(ErrorCode.ENGINE_CONFIG_ERROR, "uiFields 含空字段");
            }
            if (field.terminals() == null || field.terminals().stream().anyMatch(terminal::matches)) {
                fields.add(field);
            }
        }
        extensions.applyForm(context, fields);
        return new Result(config.productCode(), config.productName(), config.version(), configSource, terminal.name(),
                List.copyOf(fields), config.validators() == null ? List.of() : config.validators(),
                List.copyOf(context.appliedHooks()), config.customExtHooks() == null ? List.of() : config.customExtHooks(),
                MDC.get(TraceIdFilter.MDC_KEY));
    }
}
