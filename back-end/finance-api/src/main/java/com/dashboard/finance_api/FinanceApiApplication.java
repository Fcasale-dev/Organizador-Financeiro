package com.dashboard.finance_api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class FinanceApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(FinanceApiApplication.class, args);
    }
}
