package com.classfit.service;

import com.classfit.support.NotificationOutbox;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.classfit.context.BaseContext;
import com.classfit.dto.AdminBookingRefundDTO;
import com.classfit.entity.*;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.*;
import com.classfit.support.ScheduleStockService;
import com.classfit.support.WaitlistPromotionService;
import com.classfit.utils.OrderNoGenerator;
import com.classfit.vo.AdminBookingRefundVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class BookingRefundService {
    public static final String ADMIN_REFUND_MARKER = "admin-booking-refund:";
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final BookingMapper bookings;
    private final CourseScheduleMapper schedules;
    private final PaymentOrderMapper payments;
    private final RefundRecordMapper refunds;
    private final DeductionRecordMapper deductions;
    private final OperationLogMapper logs;
    private final UserMapper users;
    private final WaitlistPromotionService waitlist;
    private final ScheduleStockService stock;
    private final BookingRefundBenefits benefits;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final NotificationOutbox notificationEvents;

    public record ScheduleCancellation(int affectedBookings, BigDecimal refundAmount) {}

    /** 调用者已持有场次行锁，并已关闭场次和候补。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public ScheduleCancellation cancelSchedule(Long scheduleId, String reason, LocalDateTime now) {
        var ids = jdbc.queryForList("""
                SELECT id FROM booking WHERE schedule_id = ? AND status IN (0,1) AND deleted = 0 ORDER BY id
                """, Long.class, scheduleId);
        int affected = 0;
        BigDecimal total = ZERO;
        for (Long id : ids) {
            Booking booking = lockBooking(id);
            if (booking == null || booking.getStatus() != 0 && booking.getStatus() != 1) {
                continue;
            }
            boolean refundCash = booking.getStatus() == 1 && booking.getPayAmount().signum() > 0;
            PaymentOrder payment = payments.findForBooking(id, true);
            if (refundCash) {
                total = total.add(createScheduleRefund(booking, payment, reason, now));
            } else {
                if (payment != null && payment.getStatus() == 0) {
                    jdbc.update("UPDATE payment_order SET status = 2, close_time = ? WHERE id = ? AND status = 0",
                            now, payment.getId());
                }
                benefits.returnCredit(booking, now);
                benefits.returnCoupon(booking, now);
            }
            jdbc.update("""
                    UPDATE booking SET status = ?, cancel_time = ?, cancel_source = 2,
                        cancel_penalty = 0, liability_type = 3, cancel_reason = ? WHERE id = ?
                    """, refundCash ? 5 : 2, now, reason, id);
            notificationEvents.bookingCancelled(booking.getUserId(), id,
                    "您预约的场次已取消，请在预约详情查看处理结果。");
            affected++;
        }
        if (affected > 0) {
            jdbc.update("UPDATE course_schedule SET booked_count = GREATEST(booked_count - ?, 0) WHERE id = ?",
                    affected, scheduleId);
        }
        return new ScheduleCancellation(affected, total);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void recoverScheduleRefund(Long bookingId) {
        Booking booking = lockBooking(bookingId);
        if (booking == null || booking.getStatus() != 5 || !Integer.valueOf(2).equals(booking.getCancelSource())
                || booking.getPayAmount().signum() <= 0 || refunds.selectCount(Wrappers.<RefundRecord>lambdaQuery()
                    .eq(RefundRecord::getBookingId, bookingId)) > 0) {
            return;
        }
        PaymentOrder payment = payments.findForBooking(bookingId, true);
        String reason = booking.getCancelReason();
        createScheduleRefund(booking, payment, reason == null || reason.isBlank() ? "场次取消" : reason,
                LocalDateTime.now(clock));
    }

    private BigDecimal createScheduleRefund(Booking booking, PaymentOrder payment, String reason, LocalDateTime now) {
        if (payment == null || payment.getStatus() != 1 || payment.getChannel() != 1
                || !booking.getUserId().equals(payment.getUserId())) {
            throw new BusinessException(1405, "原支付单状态异常，无法发起场次退款");
        }
        BigDecimal amount = payment.getAmount().subtract(payment.getRefundAmount()).min(booking.getPayAmount());
        if (amount.signum() <= 0) {
            throw new BusinessException(1405, "原支付单没有可退金额");
        }
        RefundRecord refund = new RefundRecord();
        refund.setRefundNo(OrderNoGenerator.generate("R"));
        refund.setPaymentOrderId(payment.getId());
        refund.setBookingId(booking.getId());
        refund.setUserId(booking.getUserId());
        refund.setAmount(amount);
        refund.setReason(reason);
        refund.setStatus(0);
        refund.setChannel(1);
        refund.setCreateTime(now);
        refund.setUpdateTime(now);
        refunds.insert(refund);
        return amount;
    }

    @Transactional
    public AdminBookingRefundVO apply(Long bookingId, AdminBookingRefundDTO dto) {
        Long adminId = BaseContext.getUserId();
        if (adminId == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        Booking reference = bookings.selectById(bookingId);
        if (reference == null) {
            throw new BusinessException(1003, "预约不存在");
        }
        // 与改期、用户取消和核销保持场次在前、预约在后的加锁顺序。
        CourseSchedule schedule = schedules.selectByIdForUpdate(reference.getScheduleId());
        Booking booking = lockBooking(bookingId);
        if (booking == null) {
            throw new BusinessException(1003, "预约不存在");
        }
        if (booking.getStatus() == 5 || booking.getStatus() == 6) {
            throw new BusinessException(1203, "该预约已发起退款，请勿重复操作");
        }
        if (!List.of(1, 2, 3, 4).contains(booking.getStatus())) {
            throw new BusinessException(1405, "当前预约状态不可退款");
        }

        PaymentOrder payment = payments.findForBooking(bookingId, true);
        if (payment != null && (payment.getStatus() != 1 || payment.getChannel() != 1
                || !booking.getUserId().equals(payment.getUserId()))) {
            throw new BusinessException(1405, "当前预约状态不可退款");
        }
        if (payment == null && booking.getPayAmount().signum() > 0) {
            throw new BusinessException(1405, "当前预约状态不可退款");
        }
        BigDecimal limit = booking.getPayAmount().subtract(booking.getCancelPenalty()).max(ZERO);
        if (payment != null) {
            limit = limit.min(payment.getAmount().subtract(payment.getRefundAmount()).max(ZERO));
        }
        BigDecimal amount = dto.getAmount() == null ? limit : dto.getAmount();
        if (amount.compareTo(limit) > 0) {
            throw new BusinessException(1003, "退款金额不能超过可退金额 " + limit.toPlainString());
        }

        LocalDateTime now = LocalDateTime.now(clock);
        boolean creditsRequested = !Boolean.FALSE.equals(dto.getRefundCredits());
        boolean couponRequested = !Boolean.FALSE.equals(dto.getRefundCoupon());
        int credits = creditsRequested && benefits.canReturnCredit(booking) ? 1 : 0;
        boolean coupon = couponRequested && benefits.canReturnCoupon(booking, now);
        if (amount.signum() == 0 && credits == 0 && !coupon && booking.getPointsEarned() == 0) {
            throw new BusinessException(1405, "当前预约没有可退金额或权益");
        }

        if (payment == null) {
            payment = zeroAmountPayment(booking, now);
            payments.insert(payment);
        }
        RefundRecord refund = new RefundRecord();
        refund.setRefundNo(OrderNoGenerator.generate("R"));
        refund.setPaymentOrderId(payment.getId());
        refund.setBookingId(bookingId);
        refund.setUserId(booking.getUserId());
        refund.setAmount(amount);
        refund.setReason(dto.getReason().strip());
        refund.setStatus(0);
        refund.setChannel(1);
        refund.setOperatorId(adminId);
        refund.setRemark(ADMIN_REFUND_MARKER + (creditsRequested ? "1" : "0") + (couponRequested ? "1" : "0"));
        refund.setCreateTime(now);
        refund.setUpdateTime(now);
        refunds.insert(refund);

        jdbc.update("""
                UPDATE booking SET status = 5, cancel_time = COALESCE(cancel_time, ?), cancel_source = 3,
                    cancel_reason = ? WHERE id = ?
                """, now, refund.getReason(), bookingId);
        if (amount.signum() > 0) {
            DeductionRecord movement = new DeductionRecord();
            movement.setUserId(booking.getUserId());
            movement.setBookingId(bookingId);
            movement.setType(4);
            movement.setCredits(0);
            movement.setAmount(amount);
            movement.setRemark("申请售后退款 " + refund.getRefundNo());
            movement.setCreateTime(now);
            deductions.insert(movement);
        }
        User admin = users.selectById(adminId);
        logs.insert(OperationLog.builder().operatorId(adminId).operatorRole(2)
                .operatorName(admin == null ? "" : admin.getNickname()).action("BOOKING_REFUND")
                .targetType("booking").targetId(bookingId).detail(refund.getRefundNo() + " " + refund.getReason())
                .requestPath("/admin/booking/" + bookingId + "/refund").requestMethod("POST")
                .createTime(now).build());

        if (booking.getStatus() == 1 && schedule != null && schedule.getStartTime().isAfter(now)
                && schedule.getStatus() < 3) {
            releaseSeat(schedule);
        }
        return new AdminBookingRefundVO(refund.getRefundNo(), bookingId, amount, credits, coupon,
                0, 5, now, now.plusHours(24));
    }

    @Transactional
    public void settle(Long refundId) {
        RefundRecord reference = refunds.selectById(refundId);
        if (reference == null || reference.getBookingId() == null) {
            return;
        }
        Booking booking = lockBooking(reference.getBookingId());
        if (booking == null || booking.getStatus() != 5) {
            return;
        }
        RefundRecord refund = refunds.selectOne(Wrappers.<RefundRecord>lambdaQuery()
                .eq(RefundRecord::getId, refundId).eq(RefundRecord::getStatus, 0)
                .eq(RefundRecord::getChannel, 1).last("FOR UPDATE"));
        if (refund == null || !booking.getUserId().equals(refund.getUserId())) {
            return;
        }
        boolean admin = refund.getRemark() != null && refund.getRemark().startsWith(ADMIN_REFUND_MARKER);
        boolean system = Integer.valueOf(2).equals(booking.getCancelSource());
        if (!admin && !system && !Integer.valueOf(1).equals(booking.getCancelSource())) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        int updated = jdbc.update("""
                UPDATE payment_order SET status = 3, refund_amount = refund_amount + ?
                WHERE id = ? AND user_id = ? AND status = 1 AND channel = 1 AND deleted = 0
                  AND refund_amount + ? <= amount
                """, refund.getAmount(), refund.getPaymentOrderId(), booking.getUserId(), refund.getAmount());
        if (updated != 1) {
            throw new IllegalStateException("退款原支付单状态异常");
        }
        String choices = admin ? refund.getRemark().substring(ADMIN_REFUND_MARKER.length()) : "";
        if (system || choices.startsWith("1")) {
            benefits.returnCredit(booking, now);
        }
        if (system || choices.endsWith("1")) {
            benefits.returnCoupon(booking, now);
        }
        benefits.reversePoints(booking, refund.getId(), now);
        jdbc.update("UPDATE refund_record SET status = 1, refund_time = ? WHERE id = ?", now, refundId);
        jdbc.update("UPDATE booking SET status = 6 WHERE id = ?", booking.getId());
        notificationEvents.refunded(booking.getUserId(), refundId, refund.getRefundNo());
    }

    private Booking lockBooking(Long id) {
        return bookings.selectOne(Wrappers.<Booking>lambdaQuery().eq(Booking::getId, id).last("FOR UPDATE"));
    }

    private PaymentOrder zeroAmountPayment(Booking booking, LocalDateTime now) {
        PaymentOrder payment = new PaymentOrder();
        payment.setOrderNo(OrderNoGenerator.generate("P"));
        payment.setUserId(booking.getUserId());
        payment.setBizType(2);
        payment.setBizId(booking.getId());
        payment.setAmount(ZERO);
        payment.setStatus(1);
        payment.setChannel(1);
        payment.setPayTime(now);
        payment.setCreateTime(now);
        payment.setRemark("零元预约退款关联凭证");
        return payment;
    }

    private void releaseSeat(CourseSchedule schedule) {
        Long id = schedule.getId();
        jdbc.update("UPDATE course_schedule SET booked_count = GREATEST(booked_count - 1, 0) WHERE id = ?", id);
        if (waitlist.tryPromote(id)) {
            return;
        }
        int holds = jdbc.queryForObject("""
                SELECT COUNT(*) FROM waitlist WHERE schedule_id = ? AND deleted = 0 AND status = 1
                  AND converted_booking_id IS NULL AND expire_at > NOW()
                """, Integer.class, id);
        int groupHolds = jdbc.queryForObject("""
                SELECT COUNT(*) FROM group_buy_member m JOIN group_buy g ON m.group_id = g.id
                WHERE g.schedule_id = ? AND g.deleted = 0 AND g.status = 0 AND g.expire_time > NOW()
                  AND m.deleted = 0 AND m.status = 0 AND m.booking_id IS NULL
                """, Integer.class, id);
        int remaining = Math.max(0, schedule.getCapacity() - Math.max(0, schedule.getBookedCount() - 1)
                - holds - groupHolds);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    stock.release(id, remaining);
                } catch (RuntimeException ex) {
                    log.warn("退款后回补场次缓存失败 scheduleId={}", id, ex);
                }
            }
        });
    }
}
