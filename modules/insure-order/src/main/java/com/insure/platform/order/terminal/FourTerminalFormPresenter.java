package com.insure.platform.order.terminal;

import com.insure.platform.engine.flow.FormFlow;
import com.insure.platform.engine.flow.TerminalFormPresenter;
import org.springframework.stereotype.Component;

/** 保留配置中的字段身份和规则，向客户端增加可直接选择组件的展示信息。 */
@Component
public class FourTerminalFormPresenter implements TerminalFormPresenter {
    @Override
    public PresentedForm present(FormFlow.Result form) {
        var adapter = TerminalAdapter.resolve(null, form.terminal());
        var fields = form.uiFields().stream()
                .map(field -> new PresentedField(
                        field.fieldKey(), field.label(), field.componentType(),
                        field.required(), field.terminals(), field.options(),
                        adapter.componentId(field), adapter.displayLabel(field)))
                .toList();
        return new PresentedForm(
                form.productCode(), form.productName(), form.configVersion(), form.configSource(), adapter.name(),
                fields, form.validators(), form.appliedHooks(), form.customExtHooks(), form.traceId(),
                "元", "yyyy-MM-dd", adapter.authorizationHint());
    }
}
