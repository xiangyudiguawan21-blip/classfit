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

    @Scheduled(fixedDelayString = "${classfit.job.schedule-refund-recovery-delay:60000}")
    public void recoverPending() {
        List<Long> orphaned = jdbc.queryForList("""
                SELECT b.id FROM booking b WHERE b.status = 5 AND b.cancel_source = 2
                  AND b.deleted = 0 AND b.pay_amount > 0
                  AND NOT EXISTS (SELECT 1 FROM refund_record r WHERE r.booking_id = b.id AND r.deleted = 0)
                ORDER BY b.cancel_time DESC, b.id DESC LIMIT 100
                """, Long.class);
        for (Long id : orphaned) {
            try {
                refunds.recoverScheduleRefund(id);
            } catch (RuntimeException ex) {
                log.warn("场次退款单补建失败 bookingId={}", id, ex);
            }
        }
    }

    @Scheduled(fixedDelayString = "${classfit.job.booking-refund-delay:5000}")
    public void settlePending() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Long> pending = jdbc.queryForList("""
                SELECT r.id FROM refund_record r JOIN booking b ON b.id = r.booking_id AND b.deleted = 0
                WHERE r.status = 0 AND r.channel = 1 AND r.deleted = 0 AND b.status = 5
                  AND (b.cancel_source IN (1,2) OR r.remark LIKE CONCAT(?, '%')) AND r.update_time <= ?
                ORDER BY r.update_time, r.id LIMIT 100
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
