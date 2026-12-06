package com.insure.platform.engine.flow;

/** 由终端适配模块补齐展示信息，通用流程只负责表单字段与扩展点。 */
public interface TerminalFormPresenter {
    Object present(FormFlow.Result form);
}
