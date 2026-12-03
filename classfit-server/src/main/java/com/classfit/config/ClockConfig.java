package com.classfit.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * 全局可测时钟（指南红线5）
 * 所有开售、待支付截止、核销窗口等时间判断一律使用 LocalDateTime.now(clock)，
 * 禁止硬编码 LocalDateTime.now()。
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.system(ZoneId.of("Asia/Shanghai"));
    }
}
