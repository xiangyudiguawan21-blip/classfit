package com.classfit.job;

import com.classfit.service.BookingRefundService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class BookingRefundSettlementJob {
    private final BookingRefundService refunds;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${classfit.job.booking-refund-delay:5000}")
    public void settlePending() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Long> pending = jdbc.queryForList("""
                SELECT id FROM refund_record WHERE status = 0 AND channel = 1 AND deleted = 0
                  AND booking_id IS NOT NULL AND remark LIKE CONCAT(?, '%') AND update_time <= ?
                ORDER BY update_time, id LIMIT 100
                """, Long.class, BookingRefundService.ADMIN_REFUND_MARKER, now);
        for (Long id : pending) {
            try {
                refunds.settle(id);
            } catch (RuntimeException ex) {
                log.warn("模拟退款结算失败，稍后重试 refundId={}", id, ex);
                jdbc.update("UPDATE refund_record SET update_time = ? WHERE id = ? AND status = 0",
                        now.plusMinutes(1), id);
            }
        }
    }
}
