package com.insure.platform.mock;

import com.insure.platform.common.PaySignatures;
import com.insure.platform.common.TraceIdFilter;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** 独立进程，只显式引入两个公共基础组件，不装配主服务的支付或核保逻辑。 */
@SpringBootApplication
@Import({PaySignatures.class, TraceIdFilter.class})
public class MockDownstreamApplication {
    public static void main(String[] args) {
        SpringApplication.run(MockDownstreamApplication.class, args);
    }
}
