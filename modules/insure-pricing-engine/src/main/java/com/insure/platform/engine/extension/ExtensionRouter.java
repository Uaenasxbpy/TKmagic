package com.insure.platform.engine.extension;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.spi.ProductExt;
import com.insure.platform.common.model.ProductMetaConfig.UiField;
import com.insure.platform.common.spi.RateAdjustExtPoint;
import com.insure.platform.common.spi.UiFieldExtPoint;
import com.insure.platform.common.spi.ValidateExtPoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;

/** 配置决定扩展编码的顺序；同阶段同编码的多个实现按 priority 升序调用。 */
@Component
public class ExtensionRouter {
    private static final Logger log = LoggerFactory.getLogger(ExtensionRouter.class);
    private final Set<String> knownCodes = new HashSet<>();
    private final Map<String, List<Binding<UiFieldExtPoint>>> forms;
    private final Map<String, List<Binding<ValidateExtPoint>>> checks;
    private final Map<String, List<Binding<RateAdjustExtPoint>>> adjustments;

    public ExtensionRouter(List<UiFieldExtPoint> forms, List<ValidateExtPoint> checks, List<RateAdjustExtPoint> adjustments) {
        this.forms = index(forms);
        this.checks = index(checks);
        this.adjustments = index(adjustments);
    }

    private record Binding<T>(T bean, int priority, String className) {}

    private <T> Map<String, List<Binding<T>>> index(List<T> beans) {
        Map<String, List<Binding<T>>> result = new HashMap<>();
        for (T bean : beans) {
            Class<?> type = AopUtils.getTargetClass(bean);
            ProductExt metadata = AnnotatedElementUtils.findMergedAnnotation(type, ProductExt.class);
            if (metadata == null) {
                continue;
            }
            String code = metadata.extCode();
            if (code.isBlank()) {
                throw new IllegalArgumentException("扩展编码不能为空：" + type.getName());
            }
            knownCodes.add(code);
            result.computeIfAbsent(code, ignored -> new ArrayList<>())
                    .add(new Binding<>(bean, metadata.priority(), type.getName()));
        }
        result.values().forEach(bindings -> bindings.sort(Comparator.comparingInt(Binding<T>::priority)
                .thenComparing(Binding::className)));
        return result;
    }

    public void applyForm(InsureContext context, List<UiField> fields) {
        route(context, forms, hook -> hook.apply(context, fields));
    }

    public void validate(InsureContext context) {
        route(context, checks, hook -> hook.apply(context));
    }

    public void adjustRate(InsureContext context) {
        route(context, adjustments, hook -> hook.apply(context));
    }

    private <T> void route(InsureContext context, Map<String, List<Binding<T>>> registry, Consumer<T> invoke) {
        List<String> codes = context.config().customExtHooks();
        if (codes == null || codes.isEmpty()) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (String code : codes) {
            if (!knownCodes.contains(code)) {
                log.warn("[UNKNOWN_EXT_HOOK] traceId={} productCode={} extCode={}",
                        MDC.get("traceId"), context.config().productCode(), code);
                throw new BizException(ErrorCode.ENGINE_CONFIG_ERROR, "未注册的产品扩展 " + code);
            }
            if (!seen.add(code)) {
                throw new BizException(ErrorCode.ENGINE_CONFIG_ERROR, "重复配置的产品扩展 " + code);
            }
            List<Binding<T>> bindings = registry.getOrDefault(code, List.of());
            for (Binding<T> binding : bindings) {
                invoke.accept(binding.bean());
            }
            if (!bindings.isEmpty()) {
                context.appliedHooks().add(code);
            }
        }
    }
}
