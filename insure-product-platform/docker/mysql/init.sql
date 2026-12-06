CREATE DATABASE IF NOT EXISTS insure_platform CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE insure_platform;

CREATE TABLE IF NOT EXISTS t_product_config (
    id BIGINT NOT NULL AUTO_INCREMENT,
    product_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    product_name VARCHAR(128),
    version INT NOT NULL,
    -- 使用文本保存配置，读取端可以检测历史配置损坏并回退到快照。
    config_json LONGTEXT NOT NULL,
    status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    remark VARCHAR(255),
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_product_version (product_code, version),
    KEY idx_product_status (product_code, status),
    CONSTRAINT chk_product_version CHECK (version > 0),
    CONSTRAINT chk_product_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 同一产品的发布与回滚共用一行锁，首次发布时也能串行分配版本号。
CREATE TABLE IF NOT EXISTS t_product_config_lock (
    product_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL PRIMARY KEY
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
