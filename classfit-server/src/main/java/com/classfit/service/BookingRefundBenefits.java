package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.classfit.entity.Booking;
import com.classfit.entity.DeductionRecord;
import com.classfit.mapper.DeductionRecordMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
class BookingRefundBenefits {
    private final JdbcTemplate jdbc;
    private final DeductionRecordMapper deductions;

    boolean canReturnCredit(Booking booking) {
        if (booking.getCardId() == null) {
            return false;
        }
        Integer remainingCharge = jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE d.type WHEN 1 THEN ABS(d.credits) WHEN 2 THEN -ABS(d.credits) ELSE 0 END), 0)
                FROM deduction_record d JOIN membership_card c ON c.id = d.card_id
                WHERE d.deleted = 0 AND d.booking_id = ? AND d.user_id = ? AND d.card_id = ?
                  AND c.deleted = 0 AND c.type = 1 AND c.status IN (1, 2, 3) AND c.used_credits > 0
                """, Integer.class, booking.getId(), booking.getUserId(), booking.getCardId());
        return remainingCharge != null && remainingCharge > 0;
    }

    boolean canReturnCoupon(Booking booking, LocalDateTime now) {
        return couponTemplate(booking, now, false) != null;
    }

    void returnCredit(Booking booking, LocalDateTime now) {
        if (!canReturnCredit(booking)) {
            return;
        }
        int updated = jdbc.update("""
                UPDATE membership_card SET used_credits = used_credits - 1,
                    status = CASE WHEN status = 2 AND (valid_until IS NULL OR valid_until > ?) THEN 1 ELSE status END,
                    version = version + 1
                WHERE id = ? AND user_id = ? AND deleted = 0 AND type = 1
                  AND status IN (1, 2, 3) AND used_credits > 0
                """, now, booking.getCardId(), booking.getUserId());
        if (updated == 0) {
            return;
        }
        Integer balance = jdbc.queryForObject("SELECT total_credits - used_credits FROM membership_card WHERE id = ?",
                Integer.class, booking.getCardId());
        DeductionRecord movement = new DeductionRecord();
        movement.setUserId(booking.getUserId());
        movement.setCardId(booking.getCardId());
        movement.setBookingId(booking.getId());
        movement.setType(2);
        movement.setCredits(1);
        movement.setAmount(BigDecimal.ZERO);
        movement.setBalanceCredits(balance);
        movement.setRemark("售后退款退次");
        movement.setCreateTime(now);
        deductions.insert(movement);
    }

    void returnCoupon(Booking booking, LocalDateTime now) {
        Long templateId = couponTemplate(booking, now, true);
        if (templateId == null) {
            return;
        }
        jdbc.update("UPDATE user_coupon SET status = 0, used_booking_id = NULL, used_at = NULL WHERE id = ?",
                booking.getUserCouponId());
        jdbc.update("UPDATE coupon SET used_num = GREATEST(used_num - 1, 0) WHERE id = ?", templateId);
    }

    private Long couponTemplate(Booking booking, LocalDateTime now, boolean lock) {
        if (booking.getUserCouponId() == null) {
            return null;
        }
        List<Long> matches = jdbc.queryForList("""
                SELECT coupon_id FROM user_coupon
                WHERE id = ? AND user_id = ? AND used_booking_id = ? AND status = 1 AND deleted = 0 AND expired_at > ?
                """ + (lock ? " FOR UPDATE" : ""), Long.class,
                booking.getUserCouponId(), booking.getUserId(), booking.getId(), now);
        return matches.isEmpty() ? null : matches.get(0);
    }

    void reversePoints(Booking booking, Long refundId, LocalDateTime now) {
        // 与核销积分任务争用同一事件行。任务尚未发放时取消事件，否则只回退已实际入账的积分。
        jdbc.update("""
                UPDATE mq_outbox SET status = 2, error_msg = '预约已退款，取消待发积分'
                WHERE topic = ? AND biz_id = ? AND status = 0 AND deleted = 0
                """, CoachWorkbenchService.POINTS_EVENT, booking.getId());
        List<Integer> earned = jdbc.queryForList("""
                SELECT change_points FROM points_record
                WHERE biz_type = 'booking' AND biz_id = ? AND user_id = ? AND type = 1 AND deleted = 0
                FOR UPDATE
                """, Integer.class, booking.getId(), booking.getUserId());
        int credit = earned.stream().mapToInt(Integer::intValue).sum();
        if (credit <= 0) {
            return;
        }

        Integer balance = jdbc.queryForObject("SELECT points FROM user WHERE id = ? FOR UPDATE",
                Integer.class, booking.getUserId());
        int reversal = Math.min(credit, balance);
        if (reversal <= 0) {
            return;
        }
        jdbc.update("UPDATE user SET points = points - ? WHERE id = ?", reversal, booking.getUserId());
        jdbc.update("""
                INSERT INTO points_record (id, user_id, type, change_points, balance, biz_type, biz_id, remark, create_time)
                VALUES (?, ?, 6, ?, ?, 'refund', ?, '售后退款回退核销积分', ?)
                """, IdWorker.getId(), booking.getUserId(), -reversal, balance - reversal, refundId, now);
    }
}
