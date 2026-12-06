package com.insure.platform.app.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
    @Bean
    public OpenAPI metaInsureOpenApi() {
        return new OpenAPI().info(new Info()
                .title("MetaInsure Platform API")
                .version("1.0.0")
                .description("配置驱动保险产品工厂：产品版本发布、动态表单与算费引擎、四端投保及聚合支付平台接口"));
    }
}
