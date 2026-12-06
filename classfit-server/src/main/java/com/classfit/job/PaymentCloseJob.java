package com.classfit.job;

import com.classfit.support.NotificationOutbox;
import com.classfit.constant.RedisConstant;
import com.classfit.entity.DeductionRecord;
import com.classfit.mapper.DeductionRecordMapper;
import com.classfit.support.ScheduleStockService;
import com.classfit.support.WaitlistPromotionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.classfit.mapper.CourseScheduleMapper;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 待支付订单超时关单任务（3.4.2 支付截止唯一口径）：
 * 每分钟扫描 booking.status=0 且 pay_expire_time < now() 的订单，原子置 2（系统取消）、
 * 关支付单、按取消口径退券/退次、回补库存。历史 pay_expire_time 为空的订单按
 * create_time + 15min 兜底扫描（只关单，不回写）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentCloseJob {

    private final JdbcTemplate jdbcTemplate;
    private final DeductionRecordMapper deductionRecordMapper;
    private final ScheduleStockService scheduleStockService;
    private final WaitlistPromotionService waitlistPromotionService;
    private final Clock clock;
    private final NotificationOutbox notificationEvents;
    private final CourseScheduleMapper scheduleMapper;
    private final TransactionTemplate transactions;

    @Scheduled(fixedDelayString = "${classfit.job.pay-close-delay:60000}")
    public void closeExpiredPending() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, user_id, schedule_id, card_id, user_coupon_id FROM booking " +
                        "WHERE deleted = 0 AND status = 0 AND (" +
                        "  pay_expire_time IS NOT NULL AND pay_expire_time < NOW() " +
                        "  OR (pay_expire_time IS NULL AND create_time < DATE_SUB(NOW(), INTERVAL 15 MINUTE))" +
                        ") LIMIT 200");
        if (rows.isEmpty()) {
            return;
        }
        int closed = 0;
        for (Map<String, Object> row : rows) {
            Long bookingId = ((Number) row.get("id")).longValue();
            try {
                if (Boolean.TRUE.equals(transactions.execute(status -> closeOne(bookingId,
                        ((Number) row.get("user_id")).longValue(),
                        ((Number) row.get("schedule_id")).longValue(),
                        (Number) row.get("card_id"),
                        (Number) row.get("user_coupon_id"))))) {
                    closed++;
                }
            } catch (Exception e) {
                log.error("关单失败 bookingId={}", bookingId, e);
            }
        }
        if (closed > 0) {
            log.info("PaymentCloseJob: 本轮关闭超时待支付订单 {} 笔", closed);
        }
    }

    private boolean closeOne(Long bookingId, Long userId, Long scheduleId,
                            Number cardId, Number userCouponId) {
        LocalDateTime now = LocalDateTime.now(clock);
        scheduleMapper.selectByIdForUpdate(scheduleId);
        int updated = jdbcTemplate.update(
                "UPDATE booking SET status = 2, cancel_time = ?, cancel_source = 2 " +
                        "WHERE id = ? AND status = 0 AND deleted = 0",
                now, bookingId);
        if (updated == 0) {
            return false;
        }
        jdbcTemplate.update(
                "UPDATE payment_order SET status = 2, close_time = ? " +
                        "WHERE biz_type = 2 AND biz_id = ? AND status = 0",
                now, bookingId);

        // 券原路退回（未过期）
        if (userCouponId != null) {
            int couponUpdated = jdbcTemplate.update(
                    "UPDATE user_coupon SET status = 0, used_booking_id = NULL, used_at = NULL " +
                            "WHERE id = ? AND user_id = ? AND status = 1 AND expired_at > NOW()",
                    userCouponId.longValue(), userId);
            if (couponUpdated > 0) {
                jdbcTemplate.update(
                        "UPDATE coupon SET used_num = GREATEST(used_num - 1, 0) WHERE id = (" +
                                "SELECT coupon_id FROM user_coupon WHERE id = ?)",
                        userCouponId.longValue());
            }
        }
        // 次卡退整次
        if (cardId != null) {
            int cardUpdated = jdbcTemplate.update(
                    "UPDATE membership_card SET used_credits = used_credits - 1, version = version + 1 " +
                            "WHERE id = ? AND user_id = ? AND type = 1 AND used_credits > 0",
                    cardId.longValue(), userId);
            if (cardUpdated > 0) {
                Integer used = jdbcTemplate.queryForObject(
                        "SELECT used_credits FROM membership_card WHERE id = ?", Integer.class, cardId.longValue());
                Integer total = jdbcTemplate.queryForObject(
                        "SELECT total_credits FROM membership_card WHERE id = ?", Integer.class, cardId.longValue());
                DeductionRecord record = new DeductionRecord();
                record.setUserId(userId);
                record.setCardId(cardId.longValue());
                record.setBookingId(bookingId);
                record.setType(2);
                record.setCredits(1);
                record.setAmount(java.math.BigDecimal.ZERO);
                record.setBalanceCredits((total == null ? 0 : total) - (used == null ? 0 : used));
                record.setRemark("待支付超时关单退次");
                record.setCreateTime(now);
                record.setUpdateTime(now);
                deductionRecordMapper.insert(record);
            }
        }

        // 释放名额：优先触发候补递补，无候补才回补可售库存
        jdbcTemplate.update(
                "UPDATE course_schedule SET booked_count = GREATEST(booked_count - 1, 0) WHERE id = ?", scheduleId);
        if (!waitlistPromotionService.tryPromote(scheduleId)) {
            Integer bookedAfter = jdbcTemplate.queryForObject(
                    "SELECT booked_count FROM course_schedule WHERE id = ?", Integer.class, scheduleId);
            Integer capacity = jdbcTemplate.queryForObject(
                    "SELECT capacity FROM course_schedule WHERE id = ?", Integer.class, scheduleId);
            scheduleStockService.release(scheduleId, Math.max(
                    (capacity == null ? 0 : capacity) - (bookedAfter == null ? 0 : bookedAfter), 0));
        }
        notificationEvents.bookingCancelled(userId, bookingId, "您的预约因超过支付时限已自动取消。");
        return true;
    }
}
