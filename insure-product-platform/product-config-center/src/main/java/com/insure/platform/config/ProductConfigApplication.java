package com.insure.platform.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.insure.platform")
public class ProductConfigApplication {
    public static void main(String[] args) {
        SpringApplication.run(ProductConfigApplication.class, args);
    }
}
