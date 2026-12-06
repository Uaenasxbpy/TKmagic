USE insure_platform;

CREATE TABLE IF NOT EXISTS t_insure_order (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    order_no VARCHAR(64) NOT NULL,
    product_code VARCHAR(64) NOT NULL,
    config_version INT NOT NULL,
    terminal VARCHAR(24) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    insured_name VARCHAR(128) NOT NULL,
    insured_id_card VARCHAR(32) NOT NULL,
    insured_age INT NOT NULL,
    coverage_amount DECIMAL(14,2) NOT NULL,
    premium DECIMAL(12,2) NOT NULL,
    ext_fields_json TEXT,
    request_snapshot_json LONGTEXT NOT NULL,
    order_status VARCHAR(24) NOT NULL,
    underwrite_no VARCHAR(64),
    policy_no VARCHAR(64),
    bridge_retry_at DATETIME(3),
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_order_no (order_no),
    KEY idx_order_bridge_retry (order_status,bridge_retry_at,id),
    CONSTRAINT chk_order_status CHECK (order_status IN ('INIT','UNDERWRITING','WAIT_PAY','PAID','ISSUED','UNDERWRITE_REJECTED','CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE IF NOT EXISTS t_user_bank_card (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id VARCHAR(64) NOT NULL,
    bank_code VARCHAR(32) NOT NULL,
    card_no_mask VARCHAR(32) NOT NULL,
    agreement_no VARCHAR(64) NOT NULL,
    bind_status VARCHAR(16) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_agreement_no (agreement_no),
    CONSTRAINT chk_bind_status CHECK (bind_status IN ('ACTIVE','UNBOUND'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE IF NOT EXISTS t_payment_order (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    pay_no VARCHAR(64) NOT NULL,
    biz_order_no VARCHAR(64) NOT NULL,
    channel_code VARCHAR(24) NOT NULL,
    channel_trade_no VARCHAR(96),
    agreement_no VARCHAR(64),
    amount DECIMAL(12,2) NOT NULL,
    pay_status VARCHAR(16) NOT NULL,
    fail_reason VARCHAR(255),
    paid_at DATETIME(3),
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_pay_no (pay_no),
    UNIQUE KEY uk_biz_order_no (biz_order_no),
    UNIQUE KEY uk_channel_trade_no (channel_trade_no),
    KEY idx_payment_retry (pay_status,updated_at,id),
    CONSTRAINT chk_pay_status CHECK (pay_status IN ('INIT','PAYING','SUCCESS','FAILED','CLOSED')),
    CONSTRAINT chk_pay_amount CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE IF NOT EXISTS t_pay_callback_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    channel_code VARCHAR(32) NOT NULL,
    pay_no VARCHAR(64),
    channel_trade_no VARCHAR(96),
    raw_body TEXT NOT NULL,
    verify_status VARCHAR(16) NOT NULL,
    handle_status VARCHAR(16) NOT NULL,
    trace_id VARCHAR(128),
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    KEY idx_callback_pay (pay_no,id),
    CONSTRAINT chk_verify_status CHECK (verify_status IN ('PASS','FAIL')),
    CONSTRAINT chk_handle_status CHECK (handle_status IN ('SUCCESS','DUPLICATE','ERROR'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
