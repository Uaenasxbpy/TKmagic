package com.insure.platform.config.api;

import com.insure.platform.common.model.ProductMetaConfig;
import com.insure.platform.common.web.ApiResponse;
import com.insure.platform.config.service.ActiveConfigService;
import com.insure.platform.config.service.ProductVersionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 提供发布、生效读取、回滚和历史查询四个入口，由服务层处理版本与缓存。 */
@RestController
@RequestMapping("/api/v1/products")
@Tag(name = "产品配置", description = "管理发布版本并读取运行时生效配置")
public class ProductConfigController {
    private final ProductVersionService versions;
    private final ActiveConfigService active;

    public ProductConfigController(ProductVersionService versions, ActiveConfigService active) {
        this.versions = versions;
        this.active = active;
    }

    @PostMapping("/configs/publish")
    @Operation(summary = "发布配置并自动分配版本")
    public ApiResponse<VersionInfo> publish(@RequestBody ProductMetaConfig config) {
        return ApiResponse.ok(versions.publish(config));
    }

    @GetMapping("/{productCode}/active")
    @Operation(summary = "读取当前生效配置及来源")
    public ApiResponse<ActiveConfig> active(@PathVariable String productCode) {
        return ApiResponse.ok(active.active(productCode));
    }

    @PostMapping("/{productCode}/rollback/{targetVersion}")
    @Operation(summary = "重新激活已有版本")
    public ApiResponse<VersionInfo> rollback(@PathVariable String productCode, @PathVariable int targetVersion) {
        return ApiResponse.ok(versions.rollback(productCode, targetVersion));
    }

    @GetMapping("/{productCode}/versions")
    @Operation(summary = "按版本号降序查询历史")
    public ApiResponse<List<VersionInfo>> versions(@PathVariable String productCode) {
        return ApiResponse.ok(versions.versions(productCode));
    }
}
