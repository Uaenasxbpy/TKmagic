package com.insure.platform.mock;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class InsuranceEndpoints {
    record Underwrite(boolean approved, String underwriteNo, String reason) {}
    record Policy(String policyNo) {}
    private final MockLedger ledger;
    private final FaultControl fault;

    public InsuranceEndpoints(MockLedger ledger, FaultControl fault) { this.ledger = ledger; this.fault = fault; }

    @PostMapping("/mock/underwrite/apply")
    public Underwrite underwrite(@RequestHeader("X-Order-No") String orderNo, @RequestBody Map<String, Object> mapped) {
        requireMapping(mapped);
        MockLedger.Receipt receipt = ledger.receipt("UNDERWRITE", orderNo, fault.current() != FaultControl.Mode.UNDERWRITE_REJECT);
        return new Underwrite(receipt.approved(), receipt.number(), receipt.approved() ? null : "模拟核保拒绝");
    }

    @PostMapping("/mock/policy/issue")
    public Policy issue(@RequestHeader("X-Order-No") String orderNo, @RequestBody Map<String, Object> mapped) {
        requireMapping(mapped);
        return new Policy(ledger.receipt("POLICY", orderNo, true).number());
    }

    private static void requireMapping(Map<String, Object> mapped) {
        if (mapped.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "下游映射报文不能为空");
    }
}
