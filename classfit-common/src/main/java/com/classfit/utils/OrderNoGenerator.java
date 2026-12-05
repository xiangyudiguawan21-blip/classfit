package com.classfit.utils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 业务单号生成器（2.4 业务单号规则）：
 * 预约 B / 支付 P / 退款 R / 会员卡 C / 拼团 G / 兑换 E + yyyyMMddHHmmss + 6 位随机序列
 */
public final class OrderNoGenerator {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private OrderNoGenerator() {
    }

    public static String generate(String prefix) {
        LocalDateTime now = LocalDateTime.now(Clock.system(ZoneId.of("Asia/Shanghai")));
        int seq = ThreadLocalRandom.current().nextInt(1_000_000);
        return prefix + now.format(TS) + String.format("%06d", seq);
    }
}
