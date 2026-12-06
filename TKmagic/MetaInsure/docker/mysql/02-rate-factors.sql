-- 同时支持新卷初始化和已有 Phase 1 数据库补表；重复执行保留已有费率。
USE insure_platform;

CREATE TABLE IF NOT EXISTS t_rate_factor (
    id BIGINT NOT NULL AUTO_INCREMENT,
    table_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    factor_key VARCHAR(128) COLLATE utf8mb4_bin NOT NULL,
    base_rate DECIMAL(12,6) NOT NULL,
    remark VARCHAR(255),
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_table_factor (table_code, factor_key),
    CONSTRAINT chk_base_rate CHECK (base_rate > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO t_rate_factor (table_code, factor_key, base_rate, remark) VALUES
    ('RATE_TABLE_MED_2025', 'AGE_0_17',  160.000000, '0 至 17 周岁，每百万元保额的示例年保费'),
    ('RATE_TABLE_MED_2025', 'AGE_18_40', 220.000000, '18 至 40 周岁，每百万元保额的示例年保费'),
    ('RATE_TABLE_MED_2025', 'AGE_41_60', 380.000000, '41 至 60 周岁，每百万元保额的示例年保费'),
    ('RATE_TABLE_ACC_2025', 'JOB_CLASS_1',  50.000000, '一类职业，每十万元保额的示例年保费'),
    ('RATE_TABLE_ACC_2025', 'JOB_CLASS_2',  60.000000, '二类职业，每十万元保额的示例年保费'),
    ('RATE_TABLE_ACC_2025', 'JOB_CLASS_3',  75.000000, '三类职业，每十万元保额的示例年保费'),
    ('RATE_TABLE_ACC_2025', 'JOB_CLASS_4',  95.000000, '四类职业，每十万元保额的示例年保费'),
    ('RATE_TABLE_ACC_2025', 'JOB_CLASS_5', 140.000000, '五类职业，每十万元保额的示例年保费'),
    ('RATE_TABLE_ACC_2025', 'JOB_CLASS_6', 180.000000, '六类职业，每十万元保额的示例年保费')
ON DUPLICATE KEY UPDATE id = id;
