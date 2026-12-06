package com.insure.platform.mock.api;

import com.insure.platform.mock.service.FaultControlService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class FaultAdminController {
    public record Setting(FaultControlService.Mode mode) {}
    private final FaultControlService fault;

    public FaultAdminController(FaultControlService fault) {
        this.fault = fault;
    }

    @PostMapping("/mock/admin/fault-mode")
    public Setting change(@RequestBody Setting setting) {
        if (setting.mode() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "须指定故障模式");
        fault.set(setting.mode());
        return setting;
    }
}
