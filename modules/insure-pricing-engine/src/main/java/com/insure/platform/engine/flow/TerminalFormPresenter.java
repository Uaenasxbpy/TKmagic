package com.insure.platform.engine.flow;

import com.insure.platform.common.model.ProductMetaConfig.ComponentType;
import com.insure.platform.common.model.ProductMetaConfig.FieldOption;
import com.insure.platform.common.model.ProductMetaConfig.Validator;

import java.util.List;

/** 由终端适配模块补齐展示信息，通用流程只负责表单字段与扩展点。 */
public interface TerminalFormPresenter {

    PresentedForm present(FormFlow.Result form);

    record PresentedField(
            String fieldKey,
            String label,
            ComponentType componentType,
            Boolean required,
            List<String> terminals,
            List<FieldOption> options,
            String componentId,
            String displayLabel) {}

    record PresentedForm(
            String productCode,
            String productName,
            int configVersion,
            String configSource,
            String terminal,
            List<PresentedField> uiFields,
            List<Validator> validators,
            List<String> appliedHooks,
            List<String> customExtHooks,
            String traceId,
            String amountUnit,
            String dateFormat,
            String authorizationHint) {

        public static PresentedForm plain(FormFlow.Result form) {
            var fields = form.uiFields().stream()
                    .map(f -> new PresentedField(f.fieldKey(), f.label(), f.componentType(),
                            f.required(), f.terminals(), f.options(), null, f.label()))
                    .toList();
            return new PresentedForm(form.productCode(), form.productName(), form.configVersion(),
                    form.configSource(), form.terminal(), fields, form.validators(), form.appliedHooks(),
                    form.customExtHooks(), form.traceId(), null, null, null);
        }
    }
}
