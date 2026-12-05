package com.classfit.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.classfit.constant.RedisConstant;
import com.classfit.entity.Booking;
import com.classfit.entity.CancelRule;
import com.classfit.entity.Coupon;
import com.classfit.entity.CourseSchedule;
import com.classfit.entity.DeductionRecord;
import com.classfit.entity.MembershipCard;
import com.classfit.entity.PaymentOrder;
import com.classfit.entity.UserCoupon;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.BookingMapper;
import com.classfit.mapper.CancelRuleMapper;
import com.classfit.mapper.CouponMapper;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.DeductionRecordMapper;
import com.classfit.mapper.MembershipCardMapper;
import com.classfit.mapper.PaymentOrderMapper;
import com.classfit.mapper.UserCouponMapper;
import com.classfit.utils.OrderNoGenerator;
import com.classfit.vo.BookingCreateVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 预约落单共享组件：普通下单与候补转正共用同一套「L1 行锁容量守卫 + booking 落库 + 扣卡/核券 + 支付单」逻辑。
 * deductRedisStock=true 时内部预扣 Redis 库存（普通下单），失败自动补偿；
 * false 时名额来自候补锁位（activeHold），不扣 Redis 公共库存（3.6.4 递补转正）。
 */
@Component
@RequiredArgsConstructor
public class BookingOrderPlacer {

    private static final String CHECKIN_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BookingMapper bookingMapper;
    private final CourseScheduleMapper scheduleMapper;
    private final PaymentOrderMapper paymentOrderMapper;
    private final MembershipCardMapper membershipCardMapper;
    private final DeductionRecordMapper deductionRecordMapper;
    private final CancelRuleMapper cancelRuleMapper;
    private final CouponMapper couponMapper;
    private final UserCouponMapper userCouponMapper;
    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate stringRedisTemplate;
    private final ScheduleStockService scheduleStockService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRED, rollbackFor = Exception.class)
    public BookingCreateVO place(Long userId, Long scheduleId, Long cardId, Long userCouponId,
                                 String remark, int source, String agentSessionId,
                                 boolean deductRedisStock, Long excludeHoldWaitlistId) {
        LocalDateTime now = LocalDateTime.now(clock);
        CourseSchedule schedule = scheduleMapper.selectById(scheduleId);
        if (schedule == null) {
            throw new BusinessException(1209, "场次不存在");
        }
        checkBookable(schedule, now);
        ensureNotBooked(userId, scheduleId);
        PriceResult price = calculatePrice(schedule, cardId, userCouponId, userId, now);

        boolean stockDeducted = false;
        if (deductRedisStock) {
            if (!scheduleStockService.tryDeduct(scheduleId, expectedStock(schedule, excludeHoldWaitlistId))) {
                throw new BusinessException(1201, "该场次已约满，可加入候补");
            }
            stockDeducted = true;
        }
        try {
            return placeLocked(userId, schedule, price, cardId, userCouponId,
                    remark, source, agentSessionId, now, excludeHoldWaitlistId);
        } catch (RuntimeException ex) {
            if (stockDeducted) {
                scheduleStockService.release(scheduleId, expectedStock(schedule, excludeHoldWaitlistId));
            }
            throw ex;
        }
    }

    private BookingCreateVO placeLocked(Long userId, CourseSchedule schedule, PriceResult price,
                                        Long cardId, Long userCouponId, String remark,
                                        int source, String agentSessionId, LocalDateTime now,
                                        Long excludeHoldWaitlistId) {
        // L1 行锁 + 统一容量守卫（递补转正时排除本笔锁位自身占用的 activeHold）
        CourseSchedule locked = scheduleMapper.selectByIdForUpdate(schedule.getId());
        if (locked == null) {
            throw new BusinessException(1209, "场次不存在");
        }
        int booked = locked.getBookedCount() == null ? 0 : locked.getBookedCount();
        if (booked + activeHold(locked.getId(), excludeHoldWaitlistId) + groupLocked(locked.getId())
                >= locked.getCapacity()) {
            throw new BusinessException(1201, "该场次已约满，可加入候补");
        }

        String checkinCode = generateCheckinCode();
        Booking booking = new Booking();
        booking.setOrderNo(OrderNoGenerator.generate("B"));
        booking.setUserId(userId);
        booking.setScheduleId(locked.getId());
        booking.setVenueId(locked.getVenueId());
        booking.setCourseId(locked.getCourseId());
        booking.setCoachId(locked.getCoachId());
        booking.setCardId(cardId);
        booking.setUserCouponId(userCouponId);
        booking.setStatus(price.payAmount.signum() > 0 ? 0 : 1);
        booking.setTotalAmount(price.total);
        booking.setDiscountAmount(price.card != null ? BigDecimal.ZERO : price.couponDiscount);
        booking.setPayAmount(price.payAmount);
        booking.setPointsEarned(0);
        LocalDateTime payExpireTime = null;
        if (price.payAmount.signum() > 0) {
            payExpireTime = now.plusMinutes(15);
            if (locked.getStartTime().isBefore(payExpireTime)) {
                payExpireTime = locked.getStartTime();
            }
        }
        booking.setPayExpireTime(payExpireTime);
        booking.setCheckinCode(checkinCode);
        booking.setSource(source);
        booking.setAgentSessionId(agentSessionId);
        booking.setCancelRuleSnapshot(buildCancelRuleSnapshot());
        booking.setRemark(remark == null ? "" : remark);
        booking.setCreateTime(now);
        booking.setUpdateTime(now);
        bookingMapper.insert(booking);
        stringRedisTemplate.opsForValue()
                .set(RedisConstant.CHECKIN_CODE_KEY + checkinCode, String.valueOf(booking.getId()));

        if (price.card != null) {
            deductCard(price.card, booking, userId, now);
        }
        if (price.userCoupon != null) {
            useCoupon(price.userCoupon, booking, userId, now);
        }

        String paymentOrderNo = null;
        if (price.payAmount.signum() > 0) {
            PaymentOrder payment = new PaymentOrder();
            payment.setOrderNo(OrderNoGenerator.generate("P"));
            payment.setUserId(userId);
            payment.setBizType(2);
            payment.setBizId(booking.getId());
            payment.setAmount(price.payAmount);
            payment.setChannel(1);
            payment.setStatus(0);
            payment.setCreateTime(now);
            payment.setUpdateTime(now);
            paymentOrderMapper.insert(payment);
            paymentOrderNo = payment.getOrderNo();
        }

        int updated = jdbcTemplate.update(
                "UPDATE course_schedule SET booked_count = booked_count + 1, version = version + 1 " +
                        "WHERE id = ? AND booked_count < capacity", locked.getId());
        if (updated == 0) {
            throw new BusinessException(1201, "该场次已约满，可加入候补");
        }

        Integer stock = scheduleStockService.read(locked.getId());
        int remain = stock != null ? stock : Math.max(locked.getCapacity() - booked - 1, 0);

        BookingCreateVO vo = new BookingCreateVO();
        vo.setBookingId(String.valueOf(booking.getId()));
        vo.setOrderNo(booking.getOrderNo());
        vo.setStatus(booking.getStatus());
        vo.setTotalAmount(price.total);
        vo.setDiscountAmount(booking.getDiscountAmount());
        vo.setPayAmount(price.payAmount);
        vo.setCouponDiscount(price.couponDiscount);
        vo.setDeductCredits(price.deductCredits);
        vo.setNeedPay(price.payAmount.signum() > 0);
        vo.setPaymentOrderNo(paymentOrderNo);
        vo.setExpireTime(payExpireTime);
        vo.setRemain(remain);
        vo.setScheduleId(String.valueOf(locked.getId()));
        return vo;
    }

    // ---------------- 校验/计价/资产逻辑 ----------------

    private void checkBookable(CourseSchedule schedule, LocalDateTime now) {
        Integer status = schedule.getStatus();
        if (status == null) {
            throw new BusinessException(1207, "该场次已结束或已取消");
        }
        if (status == 4 || status == 3
                || (schedule.getEndTime() != null && !schedule.getEndTime().isAfter(now))) {
            throw new BusinessException(1207, "该场次已结束或已取消");
        }
        if (status == 2) {
            throw new BusinessException(1201, "该场次已约满，可加入候补");
        }
        if (status == 0 || (schedule.getSaleTime() != null && now.isBefore(schedule.getSaleTime()))) {
            throw new BusinessException(1206, "该场次尚未开售");
        }
    }

    private void ensureNotBooked(Long userId, Long scheduleId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM booking WHERE user_id = ? AND schedule_id = ? AND deleted = 0 " +
                        "AND status IN (0,1,3,4,5)", Long.class, userId, scheduleId);
        if (count != null && count > 0) {
            throw new BusinessException(1203, "您已预约该场次，请勿重复下单");
        }
    }

    private int expectedStock(CourseSchedule schedule, Long excludeHoldWaitlistId) {
        int capacity = schedule.getCapacity() == null ? 0 : schedule.getCapacity();
        int booked = schedule.getBookedCount() == null ? 0 : schedule.getBookedCount();
        return Math.max(capacity - booked - activeHold(schedule.getId(), excludeHoldWaitlistId)
                - groupLocked(schedule.getId()), 0);
    }

    private int activeHold(Long scheduleId, Long excludeWaitlistId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM waitlist WHERE schedule_id = ? AND deleted = 0 AND status = 1 " +
                        "AND converted_booking_id IS NULL AND expire_at > NOW() " +
                        "AND (? IS NULL OR id <> ?)",
                Integer.class, scheduleId, excludeWaitlistId, excludeWaitlistId);
        return count == null ? 0 : count;
    }

    private int groupLocked(Long scheduleId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM group_buy_member m JOIN group_buy g ON m.group_id = g.id " +
                        "WHERE g.schedule_id = ? AND g.deleted = 0 AND g.status = 0 AND g.expire_time > NOW() " +
                        "AND m.deleted = 0 AND m.status = 0 AND m.booking_id IS NULL",
                Integer.class, scheduleId);
        return count == null ? 0 : count;
    }

    private PriceResult calculatePrice(CourseSchedule schedule, Long cardId, Long couponId,
                                       Long userId, LocalDateTime now) {
        PriceResult result = new PriceResult();
        result.total = schedule.getPrice() == null ? BigDecimal.ZERO : schedule.getPrice();
        if (cardId != null && couponId != null) {
            throw new BusinessException(1401, "次卡与优惠券不可同时使用");
        }
        if (cardId != null) {
            MembershipCard card = membershipCardMapper.selectById(cardId);
            if (card == null || !userId.equals(card.getUserId())
                    || card.getStatus() == null || card.getStatus() != 1) {
                throw new BusinessException(1204, "会员卡剩余次数不足");
            }
            if (card.getValidUntil() != null && !card.getValidUntil().isAfter(now)) {
                throw new BusinessException(1204, "会员卡剩余次数不足");
            }
            if (Integer.valueOf(1).equals(card.getType())) {
                if (card.getTotalCredits() == null || card.getUsedCredits() == null
                        || card.getUsedCredits() >= card.getTotalCredits()) {
                    throw new BusinessException(1204, "会员卡剩余次数不足");
                }
                result.deductCredits = 1;
            }
            result.card = card;
            result.cardDeduct = result.total;
        }
        if (couponId != null) {
            UserCoupon userCoupon = userCouponMapper.selectById(couponId);
            if (userCoupon == null || !userId.equals(userCoupon.getUserId())
                    || !Integer.valueOf(0).equals(userCoupon.getStatus())) {
                throw new BusinessException(1401, "优惠券不可用");
            }
            if (userCoupon.getExpiredAt() != null && !userCoupon.getExpiredAt().isAfter(now)) {
                throw new BusinessException(1401, "优惠券不可用：已过期");
            }
            Coupon coupon = couponMapper.selectById(userCoupon.getCouponId());
            if (coupon == null) {
                throw new BusinessException(1401, "优惠券不可用");
            }
            if (coupon.getThresholdAmount() != null
                    && result.total.compareTo(coupon.getThresholdAmount()) < 0) {
                throw new BusinessException(1401, "未满 "
                        + coupon.getThresholdAmount().stripTrailingZeros().toPlainString() + " 元，该券不可用");
            }
            BigDecimal discount;
            if (Integer.valueOf(1).equals(coupon.getType())) {
                discount = coupon.getDiscountAmount() == null
                        ? BigDecimal.ZERO : coupon.getDiscountAmount().min(result.total);
            } else if (Integer.valueOf(2).equals(coupon.getType())) {
                BigDecimal ratio = coupon.getDiscountRatio() == null
                        ? BigDecimal.ONE : coupon.getDiscountRatio();
                discount = result.total.multiply(BigDecimal.ONE.subtract(ratio))
                        .setScale(2, RoundingMode.HALF_UP);
            } else {
                throw new BusinessException(1401, "该券不适用于约课");
            }
            result.coupon = coupon;
            result.userCoupon = userCoupon;
            result.couponDiscount = discount.min(result.total);
        }
        result.payAmount = result.card != null ? BigDecimal.ZERO
                : result.total.subtract(result.couponDiscount).max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
        return result;
    }

    private void deductCard(MembershipCard card, Booking booking, Long userId, LocalDateTime now) {
        if (Integer.valueOf(1).equals(card.getType())) {
            int updated = jdbcTemplate.update(
                    "UPDATE membership_card SET used_credits = used_credits + 1, version = version + 1 " +
                            "WHERE id = ? AND user_id = ? AND status = 1 AND used_credits < total_credits",
                    card.getId(), userId);
            if (updated == 0) {
                throw new BusinessException(1204, "会员卡剩余次数不足");
            }
        }
        Integer used = jdbcTemplate.queryForObject(
                "SELECT used_credits FROM membership_card WHERE id = ?", Integer.class, card.getId());
        Integer total = jdbcTemplate.queryForObject(
                "SELECT total_credits FROM membership_card WHERE id = ?", Integer.class, card.getId());
        DeductionRecord record = new DeductionRecord();
        record.setUserId(userId);
        record.setCardId(card.getId());
        record.setBookingId(booking.getId());
        record.setType(1);
        record.setCredits(Integer.valueOf(1).equals(card.getType()) ? 1 : 0);
        record.setAmount(BigDecimal.ZERO);
        record.setBalanceCredits((total == null ? 0 : total) - (used == null ? 0 : used));
        record.setRemark("预约课程扣次");
        record.setCreateTime(now);
        record.setUpdateTime(now);
        deductionRecordMapper.insert(record);
    }

    private void useCoupon(UserCoupon userCoupon, Booking booking, Long userId, LocalDateTime now) {
        int updated = jdbcTemplate.update(
                "UPDATE user_coupon SET status = 1, used_booking_id = ?, used_at = ? " +
                        "WHERE id = ? AND user_id = ? AND status = 0",
                booking.getId(), now, userCoupon.getId(), userId);
        if (updated == 0) {
            throw new BusinessException(1401, "优惠券不可用");
        }
        jdbcTemplate.update("UPDATE coupon SET used_num = used_num + 1 WHERE id = ?", userCoupon.getCouponId());
    }

    private String buildCancelRuleSnapshot() {
        List<CancelRule> rules = cancelRuleMapper.selectList(
                new LambdaQueryWrapper<CancelRule>().eq(CancelRule::getEnabled, 1)
                        .orderByDesc(CancelRule::getHoursBefore));
        List<Map<String, Object>> items = new ArrayList<>();
        for (CancelRule rule : rules) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("hoursBefore", rule.getHoursBefore());
            item.put("feeRatio", rule.getFeeRatio());
            item.put("deductCredits", rule.getDeductCredits());
            items.add(item);
        }
        try {
            return objectMapper.writeValueAsString(items);
        } catch (Exception e) {
            throw new BusinessException(1500, "系统内部错误");
        }
    }

    private String generateCheckinCode() {
        for (int attempt = 0; attempt < 5; attempt++) {
            StringBuilder builder = new StringBuilder(8);
            for (int i = 0; i < 8; i++) {
                builder.append(CHECKIN_CHARS.charAt(RANDOM.nextInt(CHECKIN_CHARS.length())));
            }
            String code = builder.toString();
            Long count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM booking WHERE checkin_code = ?", Long.class, code);
            if (count == null || count == 0) {
                return code;
            }
        }
        throw new BusinessException(1500, "系统内部错误");
    }

    private static class PriceResult {
        private BigDecimal total = BigDecimal.ZERO;
        private BigDecimal cardDeduct = BigDecimal.ZERO;
        private BigDecimal couponDiscount = BigDecimal.ZERO;
        private BigDecimal payAmount = BigDecimal.ZERO;
        private int deductCredits;
        private MembershipCard card;
        private Coupon coupon;
        private UserCoupon userCoupon;
    }
}
