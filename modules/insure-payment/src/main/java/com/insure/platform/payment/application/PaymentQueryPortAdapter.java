package com.insure.platform.payment.application;

import com.insure.platform.common.model.PayStatus;
import com.insure.platform.common.spi.PaymentQueryPort;
import com.insure.platform.payment.persistence.PaymentRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** 支付域向订单域提供的只读查询适配器，避免订单仓储层跨表 JOIN t_payment_order。 */
@Component
public class PaymentQueryPortAdapter implements PaymentQueryPort {
    private final PaymentRepository repository;

    public PaymentQueryPortAdapter(PaymentRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<PayStatus> findPayStatus(String bizOrderNo) {
        return repository.byBusiness(bizOrderNo).map(row -> PayStatus.valueOf(row.payStatus()));
    }
}
