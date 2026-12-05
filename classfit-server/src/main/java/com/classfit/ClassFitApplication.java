package com.classfit;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableAsync // 开启异步
@EnableScheduling // 开启定时任务（开售预热/关单/对账等）
@SpringBootApplication(scanBasePackages = "com.classfit") // 引导启动 + 扩大扫描范围
@MapperScan("com.classfit.mapper") // 扫描 Mapper
public class ClassFitApplication {
    public static void main(String[] args) {
        SpringApplication.run(ClassFitApplication.class, args);
    }
}
