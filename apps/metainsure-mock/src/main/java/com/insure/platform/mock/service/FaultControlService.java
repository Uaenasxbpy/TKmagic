package com.insure.platform.mock.service;

import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicReference;

@Service
public class FaultControlService {
    public enum Mode { NORMAL, DUPLICATE_CALLBACK, DROP_CALLBACK, TAMPER_SIGNATURE, UNDERWRITE_REJECT }

    private final AtomicReference<Mode> current = new AtomicReference<>(Mode.NORMAL);

    public Mode current() {
        return current.get();
    }

    public void set(Mode mode) {
        current.set(mode);
    }
}
