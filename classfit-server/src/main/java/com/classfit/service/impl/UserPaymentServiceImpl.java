package com.classfit.service.impl;

import com.classfit.support.NotificationOutbox;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.classfit.context.BaseContext;
import com.classfit.dto.MockPayDTO;
import com.classfit.entity.Booking;
import com.classfit.entity.CourseSchedule;
import com.classfit.entity.DeductionRecord;
import com.classfit.entity.MembershipCard;
import com.classfit.entity.PaymentOrder;
import com.classfit.entity.RefundRecord;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.BookingMapper;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.DeductionRecordMapper;
import com.classfit.mapper.MembershipCardMapper;
import com.classfit.mapper.PaymentOrderMapper;
import com.classfit.mapper.RefundRecordMapper;
import com.classfit.service.UserPaymentService;
import com.classfit.service.GroupBuyService;
import com.classfit.support.CardPaymentWindow;
import com.classfit.support.ScheduleStockService;
import com.classfit.utils.OrderNoGenerator;
import com.classfit.vo.MockPayVO;
import com.classfit.vo.PaymentOrderVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 模拟支付（3.5）：
 * - mock-pay 仅当 payment.status=0 且业务单据待支付、now <= 截止窗口时推进；
 * - bizType=2 截止守卫统一读取 booking.pay_expire_time（下单固化值，历史空值兜底）；
 * - bizType=3 按成员个人支付时钟确认，全员付齐后成团。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserPaymentServiceImpl implements UserPaymentService {

    private static final long PAY_WINDOW_MINUTES = 15;

    private final PaymentOrderMapper paymentOrderMapper;
    private final BookingMapper bookingMapper;
    private final CourseScheduleMapper scheduleMapper;
    private final MembershipCardMapper membershipCardMapper;
    private final DeductionRecordMapper deductionRecordMapper;
    private final RefundRecordMapper refundRecordMapper;
    private final JdbcTemplate jdbcTemplate;
    private final ScheduleStockService scheduleStockService;
    private final Clock clock;
    private final NotificationOutbox notificationEvents;
    private final GroupBuyService groups;

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public MockPayVO mockPay(MockPayDTO dto) {
        Long userId = currentUserId();
        if (Integer.valueOf(2).equals(dto.getChannel())) {
            throw new BusinessException(1501, "支付通道未开通");
        }
        if ("fail".equalsIgnoreCase(dto.getMockResult() == null ? "" : dto.getMockResult().trim())) {
            throw new BusinessException(1404, "模拟支付失败（联调用）");
        }

        PaymentOrder order = paymentOrderMapper.selectOne(
                new LambdaQueryWrapper<PaymentOrder>().eq(PaymentOrder::getOrderNo, dto.getOrderNo()));
        if (order == null) {
            throw new BusinessException(1003, "支付单不存在");
        }
        if (!userId.equals(order.getUserId())) {
            throw new BusinessException(1002, "无权查看该支付单");
        }
        if (Integer.valueOf(1).equals(order.getStatus())) {
            throw new BusinessException(1203, "该支付单已支付，请勿重复操作");
        }
        if (!Integer.valueOf(0).equals(order.getStatus())) {
            throw new BusinessException(1404, "支付单状态异常，请刷新后重试");
        }

        if (Integer.valueOf(1).equals(order.getBizType())) {
            // 与购卡超时关单争用支付单行锁，拿锁后再校验付款期限。
            order = paymentOrderMapper.selectOne(new LambdaQueryWrapper<PaymentOrder>()
                    .eq(PaymentOrder::getId, order.getId()).last("FOR UPDATE"));
            if (order == null || !Integer.valueOf(0).equals(order.getStatus())) {
                if (order != null && Integer.valueOf(1).equals(order.getStatus())) {
                    throw new BusinessException(1203, "该支付单已支付，请勿重复操作");
                }
                throw new BusinessException(1404, "支付单状态异常，请刷新后重试");
            }
        }

        LocalDateTime now = LocalDateTime.now(clock);
        String transactionNo = "T" + OrderNoGenerator.generate("");

        MockPayVO vo = new MockPayVO();
        vo.setOrderNo(order.getOrderNo());
        vo.setAmount(order.getAmount());
        vo.setChannel(order.getChannel() == null ? 1 : order.getChannel());
        vo.setBizType(order.getBizType());
        vo.setPayTime(now);

        if (Integer.valueOf(1).equals(order.getBizType())) {
            // 购卡：membership_card 0→1，回填有效期
            MembershipCard card = membershipCardMapper.selectById(order.getBizId());
            if (card == null || order.getCreateTime() == null
                    || !now.isBefore(CardPaymentWindow.expiresAt(order.getCreateTime()))) {
                throw new BusinessException(1404, "支付单状态异常，请刷新后重试");
            }
            LocalDateTime validFrom = now;
            LocalDateTime validUntil = null;
            if (Integer.valueOf(2).equals(card.getType())) {
                validUntil = validFrom.plusMonths(1);
            } else if (Integer.valueOf(3).equals(card.getType())) {
                validUntil = validFrom.plusYears(1);
            }
            int cardUpdated = jdbcTemplate.update(
                    "UPDATE membership_card SET status = 1, valid_from = ?, valid_until = ?, version = version + 1 " +
                            "WHERE id = ? AND user_id = ? AND status = 0 AND deleted = 0",
                    validFrom, validUntil, card.getId(), userId);
            if (cardUpdated == 0) {
                throw new BusinessException(1404, "支付单状态异常，请刷新后重试");
            }
            DeductionRecord purchaseRecord = new DeductionRecord();
            purchaseRecord.setUserId(userId);
            purchaseRecord.setCardId(card.getId());
            purchaseRecord.setType(6);
            purchaseRecord.setAmount(order.getAmount());
            purchaseRecord.setCredits(card.getTotalCredits());
            purchaseRecord.setBalanceCredits(card.getTotalCredits());
            purchaseRecord.setRemark("购卡入账");
            purchaseRecord.setCreateTime(now);
            deductionRecordMapper.insert(purchaseRecord);

            vo.setCardId(String.valueOf(card.getId()));
            vo.setCardStatus(1);
        } else if (Integer.valueOf(2).equals(order.getBizType())) {
            // 约课补差：payment 0→1 与 booking 0→1 同事务条件更新，与关单任务互斥
            Booking booking = bookingMapper.selectOne(new LambdaQueryWrapper<Booking>()
                    .eq(Booking::getId, order.getBizId()).last("FOR UPDATE"));
            if (booking == null) {
                throw new BusinessException(1404, "支付单状态异常，请刷新后重试");
            }
            if (!Integer.valueOf(0).equals(booking.getStatus())) {
                throw new BusinessException(1404, "支付单状态异常，请刷新后重试");
            }
            LocalDateTime expireTime = effectivePayExpireTime(booking);
            now = LocalDateTime.now(clock);
            vo.setPayTime(now);
            if (expireTime == null || !now.isBefore(expireTime)) {
                throw new BusinessException(1404, "支付单状态异常，请刷新后重试");
            }
            int bookingUpdated = jdbcTemplate.update(
                    "UPDATE booking SET status = 1 WHERE id = ? AND status = 0", booking.getId());
            if (bookingUpdated == 0) {
                throw new BusinessException(1404, "支付单状态异常，请刷新后重试");
            }
            CourseSchedule schedule = scheduleMapper.selectById(booking.getScheduleId());
            notificationEvents.bookingConfirmed(userId, booking.getId(), schedule == null ? null : schedule.getStartTime());
            vo.setBookingId(String.valueOf(booking.getId()));
            vo.setBookingStatus(1);
        } else if (Integer.valueOf(3).equals(order.getBizType())) {
            var confirmation = groups.confirmPayment(order, transactionNo);
            Booking booking = confirmation.booking();
            if (booking != null) {
                vo.setBookingId(booking.getId().toString());
                vo.setBookingStatus(booking.getStatus());
            }
            vo.setPayTime(confirmation.payTime());
            vo.setStatus(1);
            vo.setPointsEarned(0);
            return vo;
        } else {
            throw new BusinessException(1404, "支付类型无效");
        }

        int orderUpdated = jdbcTemplate.update(
                "UPDATE payment_order SET status = 1, transaction_no = ?, pay_time = ? " +
                        "WHERE id = ? AND status = 0",
                transactionNo, now, order.getId());
        if (orderUpdated == 0) {
            throw new BusinessException(1404, "支付单状态异常，请刷新后重试");
        }

        vo.setStatus(1);
        vo.setPointsEarned(0);
        return vo;
    }

    @Override
    public PaymentOrderVO getByOrderNo(String orderNo) {
        Long userId = currentUserId();
        PaymentOrder order = paymentOrderMapper.selectOne(
                new LambdaQueryWrapper<PaymentOrder>().eq(PaymentOrder::getOrderNo, orderNo));
        if (order == null) {
            throw new BusinessException(1003, "支付单不存在");
        }
        if (!userId.equals(order.getUserId())) {
            throw new BusinessException(1002, "无权查看该支付单");
        }

        PaymentOrderVO vo = new PaymentOrderVO();
        vo.setOrderNo(order.getOrderNo());
        vo.setBizType(order.getBizType());
        vo.setBizId(String.valueOf(order.getBizId()));
        vo.setAmount(order.getAmount());
        vo.setChannel(order.getChannel());
        vo.setStatus(order.getStatus());
        vo.setPayTime(order.getPayTime());
        vo.setCreateTime(order.getCreateTime());
        vo.setRefundAmount(order.getRefundAmount() == null ? BigDecimal.ZERO : order.getRefundAmount());
        vo.setRefundStatus(latestRefundStatus(order.getId()));

        if (Integer.valueOf(2).equals(order.getBizType())) {
            Booking booking = bookingMapper.selectById(order.getBizId());
            if (booking != null) {
                vo.setBookingStatus(booking.getStatus());
                if (Integer.valueOf(0).equals(order.getStatus())
                        && Integer.valueOf(0).equals(booking.getStatus())) {
                    vo.setExpireTime(effectivePayExpireTime(booking));
                }
            }
        } else if (Integer.valueOf(1).equals(order.getBizType())) {
            MembershipCard card = membershipCardMapper.selectById(order.getBizId());
            vo.setCardStatus(card == null ? null : card.getStatus());
        }
        return vo;
    }

    /**
     * 待支付截止窗口：优先 booking.pay_expire_time（下单固化值，改期只收紧不延长），
     * 历史数据为空时按 MIN(create_time+15min, schedule.start_time) 兜底（仅读兼容，不回写）。
     */
    private LocalDateTime effectivePayExpireTime(Booking booking) {
        if (booking.getPayExpireTime() != null) {
            return booking.getPayExpireTime();
        }
        LocalDateTime expire = booking.getCreateTime() == null
                ? LocalDateTime.now(clock).plusMinutes(PAY_WINDOW_MINUTES)
                : booking.getCreateTime().plusMinutes(PAY_WINDOW_MINUTES);
        CourseSchedule schedule = scheduleMapper.selectById(booking.getScheduleId());
        if (schedule != null && schedule.getStartTime() != null && schedule.getStartTime().isBefore(expire)) {
            expire = schedule.getStartTime();
        }
        return expire;
    }

    private Integer latestRefundStatus(Long paymentOrderId) {
        List<RefundRecord> list = refundRecordMapper.selectList(
                new LambdaQueryWrapper<RefundRecord>()
                        .eq(RefundRecord::getPaymentOrderId, paymentOrderId)
                        .orderByDesc(RefundRecord::getId)
                        .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0).getStatus();
    }

    private Long currentUserId() {
        Long userId = BaseContext.getUserId();
        if (userId == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        return userId;
    }
}
