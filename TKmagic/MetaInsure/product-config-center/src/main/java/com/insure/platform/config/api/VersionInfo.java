package com.insure.platform.config.api;

import java.time.LocalDateTime;

import com.insure.platform.config.persistence.ProductConfigRow;

public record VersionInfo(String productCode, String productName, int version, String status,
                          String remark, LocalDateTime createdAt, LocalDateTime updatedAt) {
    public static VersionInfo from(ProductConfigRow row) {
        return new VersionInfo(row.getProductCode(), row.getProductName(), row.getVersion(), row.getStatus(),
                row.getRemark(), row.getCreatedAt(), row.getUpdatedAt());
    }
}
