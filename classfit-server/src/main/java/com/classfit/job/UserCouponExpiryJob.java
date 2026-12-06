package com.classfit.job;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class UserCouponExpiryJob {
    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${classfit.job.user-coupon-expiry-delay:60000}")
    public void expireCoupons() {
        jdbc.update("""
                UPDATE user_coupon SET status = 2
                WHERE status = 0 AND deleted = 0 AND expired_at <= ?
                """, LocalDateTime.now(clock));
    }
}
