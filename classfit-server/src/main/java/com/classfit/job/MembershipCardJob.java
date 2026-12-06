package com.classfit.job;

import com.classfit.support.CardPaymentWindow;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class MembershipCardJob {
    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Scheduled(cron = "0 5 0 * * *", zone = "Asia/Shanghai")
    public void expireCards() {
        jdbc.update("""
                UPDATE membership_card SET status = 3, version = version + 1
                WHERE deleted = 0 AND status IN (1, 2) AND valid_until <= ?
                """, LocalDateTime.now(clock));
    }

    @Scheduled(fixedDelayString = "${classfit.job.card-payment-close-delay:60000}")
    public void closePendingPayments() {
        LocalDateTime now = LocalDateTime.now(clock);
        jdbc.update("""
                UPDATE payment_order SET status = 2, close_time = ?
                WHERE deleted = 0 AND biz_type = 1 AND status = 0 AND create_time <= ?
                """, now, CardPaymentWindow.cutoff(now));
    }
}
