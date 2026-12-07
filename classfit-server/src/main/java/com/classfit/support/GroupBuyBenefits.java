package com.classfit.support;

import com.classfit.entity.Booking;
import com.classfit.entity.DeductionRecord;
import com.classfit.entity.RefundRecord;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CouponMapper;
import com.classfit.mapper.DeductionRecordMapper;
import com.classfit.mapper.GroupBuyStore.Member;
import com.classfit.mapper.RefundRecordMapper;
import com.classfit.utils.OrderNoGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class GroupBuyBenefits {
    private final JdbcTemplate jdbc;
    private final CouponMapper coupons;
    private final DeductionRecordMapper deductions;
    private final RefundRecordMapper refunds;
    private final NotificationOutbox notifications;
    private final ObjectMapper json;

    public record Reservation(Long cardId, Long userCouponId, Long deductionId) {}
    public record Charge(BigDecimal amount, String remark) {}
    private record Card(int type, int total, int used) {}

    public Charge reserve(long userId, Long cardId, Long userCouponId, BigDecimal groupPrice, LocalDateTime now) {
        if (cardId != null && userCouponId != null) {
            throw new BusinessException(1401, "会员卡和优惠券不可同时使用");
        }
        if (cardId != null) {
            var cards = jdbc.query("""
                    SELECT type, total_credits, used_credits FROM membership_card
                    WHERE id = ? AND user_id = ? AND status = 1 AND deleted = 0
                      AND (valid_from IS NULL OR valid_from <= ?) AND (valid_until IS NULL OR valid_until > ?)
                    FOR UPDATE
                    """, (rs, row) -> new Card(rs.getInt(1), rs.getInt(2), rs.getInt(3)), cardId, userId, now, now);
            if (cards.isEmpty()) {
                throw new BusinessException(1204, "会员卡不可用");
            }
            Card card = cards.get(0);
            int credits = card.type() == 1 ? 1 : 0;
            if (credits > 0 && jdbc.update("""
                    UPDATE membership_card SET used_credits = used_credits + 1, version = version + 1
                    WHERE id = ? AND used_credits < total_credits
                    """, cardId) != 1) {
                throw new BusinessException(1204, "会员卡剩余次数不足");
            }
            var movement = recordCard(userId, cardId, 1, credits, Math.max(0, card.total() - card.used() - credits),
                    "拼团预扣卡权益", now);
            return new Charge(BigDecimal.ZERO, encode(new Reservation(cardId, null, movement.getId())));
        }
        if (userCouponId != null) {
            Long couponId = lockCoupon(userId, userCouponId, 0);
            var coupon = couponId == null ? null : coupons.selectById(couponId);
            if (coupon == null) {
                throw new BusinessException(1401, "优惠券不可用");
            }
            var discount = CouponPricing.bookingDiscount(coupon.getType(), coupon.getThresholdAmount(),
                    coupon.getDiscountAmount(), coupon.getDiscountRatio(), groupPrice);
            if (jdbc.update("""
                    UPDATE user_coupon SET status = 1, used_at = ?
                    WHERE id = ? AND user_id = ? AND status = 0 AND expired_at > ? AND deleted = 0
                    """, now, userCouponId, userId, now) != 1) {
                throw new BusinessException(1401, "优惠券不可用");
            }
            jdbc.update("UPDATE coupon SET used_num = used_num + 1 WHERE id = ?", couponId);
            return new Charge(groupPrice.subtract(discount).max(BigDecimal.ZERO),
                    encode(new Reservation(null, userCouponId, null)));
        }
        return new Charge(groupPrice, "");
    }

    public Reservation reservation(Member member) {
        String remark = member.paymentRemark();
        if (remark == null || !remark.startsWith("{")) {
            return new Reservation(null, null, null);
        }
        try {
            return json.readValue(remark, Reservation.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("拼团支付单中的权益记录无效", ex);
        }
    }

    public void bind(Member member, Booking booking, Reservation reservation) {
        if (reservation.deductionId() != null) {
            jdbc.update("UPDATE deduction_record SET booking_id = ? WHERE id = ? AND user_id = ?",
                    booking.getId(), reservation.deductionId(), member.userId());
        }
        if (reservation.userCouponId() != null) {
            jdbc.update("UPDATE user_coupon SET used_booking_id = ? WHERE id = ? AND user_id = ? AND status = 1",
                    booking.getId(), reservation.userCouponId(), member.userId());
        }
    }

    public void restore(Member member, LocalDateTime now) {
        Reservation reservation = reservation(member);
        if (reservation.deductionId() != null) {
            var ledger = deductions.selectById(reservation.deductionId());
            if (ledger != null && ledger.getCredits() > 0) {
                int updated = jdbc.update("""
                        UPDATE membership_card SET used_credits = used_credits - 1, version = version + 1,
                            status = CASE WHEN status = 2 AND (valid_until IS NULL OR valid_until > ?) THEN 1 ELSE status END
                        WHERE id = ? AND user_id = ? AND type = 1 AND used_credits > 0 AND deleted = 0
                        """, now, reservation.cardId(), member.userId());
                if (updated != 1) {
                    throw new IllegalStateException("拼团退次失败");
                }
                Integer balance = jdbc.queryForObject("SELECT total_credits - used_credits FROM membership_card WHERE id = ?",
                        Integer.class, reservation.cardId());
                recordCard(member.userId(), reservation.cardId(), 2, 1, balance, "拼团未成团退次", now);
            }
        }
        if (reservation.userCouponId() != null) {
            Long templateId = lockCoupon(member.userId(), reservation.userCouponId(), 1);
            if (templateId != null && jdbc.update("""
                    UPDATE user_coupon SET status = CASE WHEN expired_at > ? THEN 0 ELSE 2 END,
                        used_at = NULL WHERE id = ? AND used_booking_id IS NULL
                    """, now, reservation.userCouponId()) == 1) {
                jdbc.update("UPDATE coupon SET used_num = GREATEST(used_num - 1, 0) WHERE id = ?", templateId);
            }
        }
    }

    public void refund(Member member, LocalDateTime now, String reason) {
        jdbc.update("""
                UPDATE payment_order SET status = 3, refund_amount = amount
                WHERE id = ? AND status = 1 AND deleted = 0
                """, member.paymentOrderId());
        if (member.amount().signum() > 0) {
            RefundRecord refund = new RefundRecord();
            refund.setRefundNo(OrderNoGenerator.generate("R"));
            refund.setPaymentOrderId(member.paymentOrderId());
            refund.setUserId(member.userId());
            refund.setAmount(member.amount());
            refund.setStatus(1);
            refund.setChannel(1);
            refund.setReason(reason);
            refund.setRefundTime(now);
            refund.setCreateTime(now);
            refunds.insert(refund);
            notifications.refunded(member.userId(), refund.getId(), refund.getRefundNo());
        }
    }

    private Long lockCoupon(long userId, long userCouponId, int status) {
        var ids = jdbc.queryForList("""
                SELECT coupon_id FROM user_coupon WHERE id = ? AND user_id = ? AND status = ? AND deleted = 0
                  AND used_booking_id IS NULL FOR UPDATE
                """, Long.class, userCouponId, userId, status);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private DeductionRecord recordCard(long userId, long cardId, int type, int credits, int balance,
                                       String remark, LocalDateTime now) {
        var record = new DeductionRecord();
        record.setUserId(userId);
        record.setCardId(cardId);
        record.setType(type);
        record.setAmount(BigDecimal.ZERO);
        record.setCredits(credits);
        record.setBalanceCredits(balance);
        record.setRemark(remark);
        record.setCreateTime(now);
        deductions.insert(record);
        return record;
    }

    private String encode(Reservation reservation) {
        try {
            return json.writeValueAsString(reservation);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("无法保存拼团权益", ex);
        }
    }
}
