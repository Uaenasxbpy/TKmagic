package com.insure.platform.app;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * MetaInsure 主应用唯一启动入口。
 * 统一装配配置中心、算费引擎、投保单与聚合支付四大业务域模块。
 */
@SpringBootApplication(scanBasePackages = "com.insure.platform")
@MapperScan("com.insure.platform.config.persistence")
@EnableScheduling
public class MetaInsureApplication {
    public static void main(String[] args) {
        SpringApplication.run(MetaInsureApplication.class, args);
    }
}
