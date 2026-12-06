package com.insure.platform.mock;

import java.util.concurrent.atomic.AtomicReference;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class FaultControl {
    enum Mode { NORMAL, DUPLICATE_CALLBACK, DROP_CALLBACK, TAMPER_SIGNATURE, UNDERWRITE_REJECT }
    record Setting(Mode mode) {}
    private final AtomicReference<Mode> current = new AtomicReference<>(Mode.NORMAL);

    Mode current() { return current.get(); }

    @PostMapping("/mock/admin/fault-mode")
    public Setting change(@RequestBody Setting setting) {
        if (setting.mode() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "须指定故障模式");
        current.set(setting.mode());
        return setting;
    }
}
