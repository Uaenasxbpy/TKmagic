-- 模拟机构的交易账本与业务订单隔离，只保留查单所需数据，不保存个人信息或银行卡号。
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
