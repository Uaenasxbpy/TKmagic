-- 仿真下游独立数据库 insure_mock 中的账本表，与主业务库 insure_platform 物理隔离。
CREATE TABLE IF NOT EXISTS mock_gateway_trade (
    pay_no VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    biz_order_no VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    channel_code VARCHAR(24) NOT NULL,
    trade_no VARCHAR(64) NOT NULL UNIQUE,
    amount DECIMAL(12,2) NOT NULL,
    agreement_no VARCHAR(64),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS mock_insurance_receipt (
    operation_type VARCHAR(20) NOT NULL,
    order_no VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    receipt_no VARCHAR(64) NOT NULL UNIQUE,
    approved BOOLEAN NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (operation_type, order_no)
) ENGINE=InnoDB;
