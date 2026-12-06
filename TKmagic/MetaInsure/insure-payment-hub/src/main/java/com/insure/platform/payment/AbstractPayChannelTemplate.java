package com.insure.platform.payment;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import com.insure.platform.common.BizException;
import com.insure.platform.common.DistributedLock;
import com.insure.platform.common.ErrorCode;
import com.insure.platform.common.PaySignatures;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.client.RestClientException;

import static com.insure.platform.payment.PaymentData.*;

/** 模板统一控制锁、短事务、渠道提交和补偿投递；金额单位及业务报文字段由渠道策略定义。 */
public abstract class AbstractPayChannelTemplate {
    private static final Logger log = LoggerFactory.getLogger(AbstractPayChannelTemplate.class);
    private final PaymentStore store;
    private final PaySignatures signatures;
    private final PayGateway gateway;
    private final RecheckQueue queue;
    private final String path;

    protected AbstractPayChannelTemplate(PaymentStore store, PaySignatures signatures, PayGateway gateway, RecheckQueue queue, String path) {
        this.store = store;
        this.signatures = signatures;
        this.gateway = gateway;
        this.queue = queue;
        this.path = path;
    }

    public abstract String code();
    abstract String agreement(String supplied);
    abstract Map<String,Object> body(Row row);
    abstract Notice notice(Map<String,Object> signed);
    abstract String payField();
    abstract String tradeField();
    abstract Map<String,String> acknowledgement();

    @DistributedLock(prefix = "lock:pay:biz:")
    public Row pay(String bizNo, String requestedAgreement) {
        identifier(bizNo, 64, "bizOrderNo");
        String agreement = agreement(requestedAgreement);
        Opened opened;
        try {
            opened = store.open(bizNo, code(), agreement);
        } catch (DuplicateKeyException conflict) {
            // 已离开失败事务，按业务唯一号重新读取，避免 rollback-only 污染幂等返回。
            Row existing = store.byBusiness(bizNo).orElseThrow(() -> PaymentData.conflict("支付流水号冲突，请重试"));
            store.checkTerms(existing, code(), agreement);
            return existing;
        }
        if (opened.dispatch()) {
            try {
                dispatch(opened.row());
            } catch (RestClientException e) {
                // 超时可能发生在网关扣款之后，保留 PAYING 并使用原 payNo 查单。
                log.warn("渠道提交结果待查 payNo={} error={}", opened.row().payNo(), e.getClass().getSimpleName());
            } finally {
                queue.schedule(opened.row().payNo());
            }
        }
        return opened.row();
    }

    void dispatch(Row row) {
        Map<String,Object> fields = new HashMap<>(body(row));
        fields.put("sign", signatures.signRequest(code(), fields));
        gateway.submit(path, fields);
    }

    Optional<Map<String,Object>> query(String payNo) {
        return gateway.query(path, payNo);
    }

    boolean authentic(Map<String,Object> fields) {
        return signatures.verifyResponse(code(), fields);
    }

    static String text(Map<String,Object> fields, String field) {
        Object value = fields.get(field);
        int limit = field.equals("channel_trade_no") || field.equals("channelTradeNo") ? 96 : 64;
        return identifier(value instanceof String s ? s : null, limit, field);
    }

    static String status(String value, String success, String failed, String closed) {
        if (value.equals(success)) return "SUCCESS";
        if (value.equals(failed)) return "FAILED";
        if (value.equals(closed)) return "CLOSED";
        throw new BizException(ErrorCode.INVALID_REQUEST, "渠道尚无可确认的终态");
    }
}
