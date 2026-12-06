package com.insure.platform.bridge.terminal;

import com.insure.platform.common.ProductMetaConfig.ComponentType;
import com.insure.platform.common.ProductMetaConfig.FieldOption;
import com.insure.platform.common.ProductMetaConfig.Validator;
import com.insure.platform.engine.flow.FormFlow;
import com.insure.platform.engine.flow.TerminalFormPresenter;
import org.springframework.stereotype.Component;

import java.util.List;

/** 保留配置中的字段身份和规则，向客户端增加可直接选择组件的展示信息。 */
@Component
public class FourTerminalFormPresenter implements TerminalFormPresenter {
    public record Field(String fieldKey, String label, ComponentType componentType, Boolean required,
                        List<String> terminals, List<FieldOption> options, String componentId, String displayLabel) {}
    public record Form(String productCode, String productName, int configVersion, String configSource, String terminal,
                       List<Field> uiFields, List<Validator> validators, List<String> appliedHooks,
                       List<String> customExtHooks, String traceId, String amountUnit, String dateFormat, String authorizationHint) {}

    @Override
    public Form present(FormFlow.Result form) {
        var adapter = TerminalAdapter.resolve(null, form.terminal());
        var fields = form.uiFields().stream().map(field -> new Field(field.fieldKey(), field.label(), field.componentType(),
                field.required(), field.terminals(), field.options(), adapter.componentId(field), adapter.displayLabel(field))).toList();
        return new Form(form.productCode(), form.productName(), form.configVersion(), form.configSource(), adapter.name(),
                fields, form.validators(), form.appliedHooks(), form.customExtHooks(), form.traceId(),
                "元", "yyyy-MM-dd", adapter.authorizationHint());
    }
}
