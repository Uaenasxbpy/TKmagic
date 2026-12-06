package com.insure.platform.config.api;

import com.insure.platform.config.persistence.ProductConfigRow;

import java.time.LocalDateTime;

public record VersionInfo(String productCode, String productName, int version, String status,
                          String remark, LocalDateTime createdAt, LocalDateTime updatedAt) {
    public static VersionInfo from(ProductConfigRow row) {
        return new VersionInfo(row.getProductCode(), row.getProductName(), row.getVersion(), row.getStatus(),
                row.getRemark(), row.getCreatedAt(), row.getUpdatedAt());
    }
}
