package com.insure.platform.common.model;

/** 业务状态只能向前推进，数据库更新同时检查旧状态。 */
public enum PayStatus {
    INIT, PAYING, SUCCESS, FAILED, CLOSED;

    public boolean canTransitionTo(PayStatus target) {
        return switch (this) {
            case INIT -> target == PAYING;
            case PAYING -> target == SUCCESS || target == FAILED || target == CLOSED;
            default -> false;
        };
    }
}
