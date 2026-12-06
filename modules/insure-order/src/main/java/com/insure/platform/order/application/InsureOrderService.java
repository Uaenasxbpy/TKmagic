package com.insure.platform.order.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.OrderStatus;
import com.insure.platform.common.model.PayStatus;
import com.insure.platform.common.spi.PaymentQueryPort;
import com.insure.platform.common.spi.ProductConfigProvider;
import com.insure.platform.engine.flow.QuoteFlow;
import com.insure.platform.order.api.OrderView;
import com.insure.platform.order.domain.InsureOrderBO;
import com.insure.platform.order.domain.OrderSnapshot;
import com.insure.platform.order.persistence.OrderRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

@Service
public class InsureOrderService {
    private final ProductConfigProvider configs;
    private final QuoteFlow quotes;
    private final OrderRepository orders;
    private final OrderProcessor processor;
    private final ObjectMapper json;
    private final ObjectProvider<PaymentQueryPort> paymentQueries;

    public InsureOrderService(ProductConfigProvider configs, QuoteFlow quotes, OrderRepository orders,
                              OrderProcessor processor, ObjectMapper json,
                              ObjectProvider<PaymentQueryPort> paymentQueries) {
        this.configs = configs;
        this.quotes = quotes;
        this.orders = orders;
        this.processor = processor;
        this.json = json;
        this.paymentQueries = paymentQueries;
    }

    public OrderView submit(InsureOrderBO input) {
        text(input.productCode(), "productCode", 64);
        text(input.userId(), "userId", 64);
        text(input.insuredName(), "insuredName", 128);
        text(input.idCard(), "idCard", 32);
        if (input.insuredAge() == null || input.insuredAge() < 0 || input.insuredAge() > 150) {
            throw invalid("insuredAge 需要有效周岁");
        }
        money(input.coverageAmount(), "coverageAmount", 12);
        var active = configs.load(input.productCode());
        var premium = quotes.execute(input.quoteRequest(), active).finalPremium();
        money(premium, "premium", 10);
        String no = "ORD_" + UUID.randomUUID().toString().replace("-", "");
        var snapshot = OrderSnapshot.capture(no, input, premium, active.config());
        String ext = write(input.extFields() == null ? Map.of() : input.extFields());
        if (ext.getBytes(StandardCharsets.UTF_8).length > 65535) throw invalid("扩展字段过长");
        String snapshotJson = write(snapshot);
        orders.register(no, input, active.config().version(), premium, ext, snapshotJson);
        processor.process(new OrderRepository.Work(no, OrderStatus.UNDERWRITING, snapshotJson, null));
        return getOrder(no);
    }

    /** 通过只读查询契约组合支付状态，避免订单仓储层跨表 JOIN 支付表。 */
    public OrderView getOrder(String orderNo) {
        OrderView base = orders.findByOrderNo(orderNo);
        PaymentQueryPort port = paymentQueries.getIfAvailable();
        PayStatus payStatus = port == null ? null : port.findPayStatus(orderNo).orElse(null);
        return base.withPayStatus(payStatus);
    }

    private String write(Object object) {
        try {
            return json.writeValueAsString(object);
        } catch (JsonProcessingException e) {
            throw invalid("订单数据无法编码");
        }
    }

    private static void text(String value, String name, int max) {
        if (value == null || value.isBlank() || value.codePointCount(0, value.length()) > max) {
            throw invalid(name + " 必填，且字符数不能超过 " + max);
        }
    }

    private static void money(BigDecimal amount, String name, int integerDigits) {
        if (amount == null || amount.signum() <= 0 || (long) amount.precision() - amount.scale() > integerDigits
                || amount.stripTrailingZeros().scale() > 2) {
            throw invalid(name + " 必须为大于零且不超过金额范围的元数值，最多两位小数");
        }
    }

    private static BizException invalid(String message) {
        return new BizException(ErrorCode.INVALID_REQUEST, message);
    }
}
