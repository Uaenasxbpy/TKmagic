package com.insure.platform.mock.api;

import com.insure.platform.mock.persistence.MockLedgerRepository;
import com.insure.platform.mock.service.FaultControlService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
public class InsuranceMockController {
    public record Underwrite(boolean approved, String underwriteNo, String reason) {}
    public record Policy(String policyNo) {}

    private final MockLedgerRepository ledger;
    private final FaultControlService fault;

    public InsuranceMockController(MockLedgerRepository ledger, FaultControlService fault) {
        this.ledger = ledger;
        this.fault = fault;
    }

    @PostMapping("/mock/underwrite/apply")
    public Underwrite underwrite(@RequestHeader("X-Order-No") String orderNo, @RequestBody Map<String, Object> mapped) {
        requireMapping(mapped);
        MockLedgerRepository.Receipt receipt = ledger.receipt("UNDERWRITE", orderNo,
                fault.current() != FaultControlService.Mode.UNDERWRITE_REJECT);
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
