package com.insure.platform.mock;

import com.insure.platform.common.web.TraceIdFilter;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** 独立下游仿真服务：使用独立数据库与渠道侧密钥，不装配主应用业务组件。 */
@SpringBootApplication
@Import(TraceIdFilter.class)
public class MockDownstreamApplication {
    public static void main(String[] args) {
        SpringApplication.run(MockDownstreamApplication.class, args);
    }
}
