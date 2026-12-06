package com.insure.platform.order.application;

import com.insure.platform.common.spi.OrderPaymentPort;
import com.insure.platform.order.persistence.OrderRepository;
import org.springframework.stereotype.Component;

/** 订单域对支付域的边界适配器：封装 t_insure_order 行锁与状态推进，参与调用方当前事务。 */
@Component
public class OrderPaymentPortAdapter implements OrderPaymentPort {
    private final OrderRepository orders;

    public OrderPaymentPortAdapter(OrderRepository orders) {
        this.orders = orders;
    }

    @Override
    public PayableOrder lockForPayment(String orderNo) {
        return orders.lockForPayment(orderNo);
    }

    @Override
    public boolean markPaymentOutcome(String orderNo, boolean paid) {
        return orders.markPaymentOutcome(orderNo, paid);
    }
}
