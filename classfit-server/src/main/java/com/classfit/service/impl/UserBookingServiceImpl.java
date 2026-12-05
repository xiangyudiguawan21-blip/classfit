package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.constant.RedisConstant;
import com.classfit.context.BaseContext;
import com.classfit.dto.BookingCancelDTO;
import com.classfit.dto.BookingCreateDTO;
import com.classfit.dto.BookingListQueryDTO;
import com.classfit.dto.BookingPreviewDTO;
import com.classfit.entity.Booking;
import com.classfit.entity.CancelRule;
import com.classfit.entity.Coach;
import com.classfit.entity.Coupon;
import com.classfit.entity.Course;
import com.classfit.entity.CourseSchedule;
import com.classfit.entity.DeductionRecord;
import com.classfit.entity.MembershipCard;
import com.classfit.entity.PaymentOrder;
import com.classfit.entity.RefundRecord;
import com.classfit.entity.UserCoupon;
import com.classfit.entity.Venue;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.BookingMapper;
import com.classfit.mapper.CancelRuleMapper;
import com.classfit.mapper.CoachMapper;
import com.classfit.mapper.CouponMapper;
import com.classfit.mapper.CourseMapper;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.DeductionRecordMapper;
import com.classfit.mapper.MembershipCardMapper;
import com.classfit.mapper.PaymentOrderMapper;
import com.classfit.mapper.RefundRecordMapper;
import com.classfit.mapper.UserCouponMapper;
import com.classfit.mapper.VenueMapper;
import com.classfit.result.PageResult;
import com.classfit.service.UserBookingService;
import com.classfit.support.ScheduleStockService;
import com.classfit.utils.OrderNoGenerator;
import com.classfit.utils.PageUtil;
import com.classfit.vo.BookingCancelVO;
import com.classfit.vo.BookingCreateVO;
import com.classfit.vo.BookingDetailVO;
import com.classfit.vo.BookingListVO;
import com.classfit.vo.BookingPreviewVO;
import com.classfit.vo.BookingQrcodeVO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class UserBookingServiceImpl implements UserBookingService {

    private static final int BOOKING_POINTS = 10;
    private static final String CHECKIN_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BookingMapper bookingMapper;
    private final CourseScheduleMapper scheduleMapper;
    private final CourseMapper courseMapper;
    private final CoachMapper coachMapper;
    private final VenueMapper venueMapper;
    private final PaymentOrderMapper paymentOrderMapper;
    private final MembershipCardMapper membershipCardMapper;
    private final DeductionRecordMapper deductionRecordMapper;
    private final RefundRecordMapper refundRecordMapper;
    private final CancelRuleMapper cancelRuleMapper;
    private final CouponMapper couponMapper;
    private final UserCouponMapper userCouponMapper;
    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate stringRedisTemplate;
    private final ScheduleStockService scheduleStockService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    // ------------------------------------------------------------------ preview

    @Override
    public BookingPreviewVO preview(BookingPreviewDTO dto) {
        Long userId = currentUserId();
        if (dto.getQuantity() != null && dto.getQuantity() != 1) {
            throw new BusinessException(1003, "当前版本仅支持预约 1 人");
        }
        CourseSchedule schedule = scheduleMapper.selectById(dto.getScheduleId());
        if (schedule == null) {
            throw new BusinessException(1209, "场次不存在或已下架");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (isFrozen(userId, now)) {
            throw new BusinessException(1004, "账号已被冻结，请稍后再试");
        }
        ensureNotBooked(userId, schedule.getId());

        PriceResult price = calculatePrice(schedule, dto.getCardId(), dto.getUserCouponId(), userId, now);
        int remain = remain(schedule);
        Availability availability = evaluateAvailability(schedule, remain, now);

        BookingPreviewVO vo = new BookingPreviewVO();
        vo.setScheduleId(String.valueOf(schedule.getId()));
        vo.setTotalAmount(price.total);
        vo.setCardDeduct(price.cardDeduct);
        vo.setCouponDiscount(price.couponDiscount);
        vo.setPayAmount(price.payAmount);
        vo.setPointsEarned(BOOKING_POINTS);
        vo.setRemain(remain);
        vo.setCanBook(availability.canBook);
        vo.setNeedPay(price.payAmount.signum() > 0);
        vo.setCardUsable(price.card != null);
        vo.setCouponUsable(price.userCoupon != null);
        vo.setCardId(dto.getCardId() == null ? null : String.valueOf(dto.getCardId()));
        vo.setUserCouponId(dto.getUserCouponId() == null ? null : String.valueOf(dto.getUserCouponId()));
        vo.setFailCode(availability.code);
        vo.setFailMsg(availability.msg);

        List<BookingPreviewVO.PriceDetail> details = new ArrayList<>();
        details.add(new BookingPreviewVO.PriceDetail("课程原价", price.total));
        if (price.card != null) {
            details.add(new BookingPreviewVO.PriceDetail(price.card.getName(), price.cardDeduct.negate()));
        } else if (price.couponDiscount.signum() > 0 && price.coupon != null) {
            details.add(new BookingPreviewVO.PriceDetail(price.coupon.getName(), price.couponDiscount.negate()));
        }
        vo.setPriceDetail(details);
        return vo;
    }

    // ------------------------------------------------------------------ create

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingCreateVO create(BookingCreateDTO dto) {
        Long userId = currentUserId();
        LocalDateTime now = LocalDateTime.now(clock);
        CourseSchedule schedule = scheduleMapper.selectById(dto.getScheduleId());
        if (schedule == null) {
            throw new BusinessException(1209, "场次不存在");
        }
        checkBookable(schedule, now);
        if (isFrozen(userId, now)) {
            throw new BusinessException(1205, "账号因爽约被冻结");
        }
        ensureNotBooked(userId, schedule.getId());
        checkRateLimit(userId);

        int source = parseSource(dto.getSource());
        if (source == 3 && (dto.getAgentSessionId() == null || dto.getAgentSessionId().isBlank())) {
            throw new BusinessException(1003, "source=agent 时 agentSessionId 必传");
        }

        String lockKey = RedisConstant.BOOKING_LOCK_KEY + userId + ":" + schedule.getId();
        Boolean locked = stringRedisTemplate.opsForValue()
                .setIfAbsent(lockKey, "1", Duration.ofSeconds(10));
        if (!Boolean.TRUE.equals(locked)) {
            throw new BusinessException(1203, "您已预约该场次，请勿重复下单");
        }

        boolean stockDeducted = false;
        try {
            PriceResult price = calculatePrice(schedule, dto.getCardId(), dto.getUserCouponId(), userId, now);
            if (!scheduleStockService.tryDeduct(schedule.getId(), expectedStock(schedule))) {
                throw new BusinessException(1201, "该场次已约满，可加入候补");
            }
            stockDeducted = true;

            // L1 行锁 + 统一容量守卫
            CourseSchedule lockedSchedule = scheduleMapper.selectByIdForUpdate(schedule.getId());
            if (lockedSchedule == null) {
                throw new BusinessException(1209, "场次不存在");
            }
            int activeHold = activeHold(lockedSchedule.getId());
            int groupLocked = groupLocked(lockedSchedule.getId());
            int booked = lockedSchedule.getBookedCount() == null ? 0 : lockedSchedule.getBookedCount();
            if (booked + activeHold + groupLocked >= lockedSchedule.getCapacity()) {
                throw new BusinessException(1201, "该场次已约满，可加入候补");
            }

            String checkinCode = generateCheckinCode();
            Booking booking = new Booking();
            booking.setOrderNo(OrderNoGenerator.generate("B"));
            booking.setUserId(userId);
            booking.setScheduleId(lockedSchedule.getId());
            booking.setVenueId(lockedSchedule.getVenueId());
            booking.setCourseId(lockedSchedule.getCourseId());
            booking.setCoachId(lockedSchedule.getCoachId());
            booking.setCardId(dto.getCardId());
            booking.setUserCouponId(dto.getUserCouponId());
            booking.setStatus(price.payAmount.signum() > 0 ? 0 : 1);
            booking.setTotalAmount(price.total);
            booking.setDiscountAmount(price.card != null ? BigDecimal.ZERO : price.couponDiscount);
            booking.setPayAmount(price.payAmount);
            booking.setPointsEarned(0);
            LocalDateTime payExpireTime = null;
            if (price.payAmount.signum() > 0) {
                payExpireTime = now.plusMinutes(15);
                if (lockedSchedule.getStartTime().isBefore(payExpireTime)) {
                    payExpireTime = lockedSchedule.getStartTime();
                }
            }
            booking.setPayExpireTime(payExpireTime);
            booking.setCheckinCode(checkinCode);
            booking.setSource(source);
            booking.setAgentSessionId(dto.getAgentSessionId());
            booking.setCancelRuleSnapshot(buildCancelRuleSnapshot());
            booking.setRemark(dto.getRemark() == null ? "" : dto.getRemark());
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
                            "WHERE id = ? AND booked_count < capacity", lockedSchedule.getId());
            if (updated == 0) {
                throw new BusinessException(1201, "该场次已约满，可加入候补");
            }

            Integer stock = scheduleStockService.read(lockedSchedule.getId());
            int remain = stock != null ? stock
                    : Math.max(lockedSchedule.getCapacity() - booked - 1, 0);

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
            vo.setScheduleId(String.valueOf(lockedSchedule.getId()));
            return vo;
        } catch (RuntimeException ex) {
            if (stockDeducted) {
                scheduleStockService.release(schedule.getId(), expectedStock(schedule));
            }
            throw ex;
        } finally {
            stringRedisTemplate.delete(lockKey);
        }
    }

    // ------------------------------------------------------------------ my

    @Override
    public PageResult<BookingListVO> my(BookingListQueryDTO dto) {
        Long userId = currentUserId();
        List<Integer> statusList = parseStatuses(dto.getStatus());
        Page<BookingListVO> page = new Page<>(dto.getPage(), dto.getPageSize());
        IPage<BookingListVO> result = bookingMapper.selectMyPage(page, userId, dto, statusList);
        return PageUtil.toPageResult(result);
    }

    // ------------------------------------------------------------------ detail

    @Override
    public BookingDetailVO detail(Long id) {
        Long userId = currentUserId();
        DetailRow row = jdbcTemplate.query(
                "SELECT b.user_id, b.id, b.order_no, b.status, b.total_amount, b.discount_amount, b.pay_amount," +
                        " b.card_id, b.user_coupon_id, b.checkin_code, b.checkin_time, b.checkin_type, b.checkin_reason," +
                        " b.checkin_by, b.cancel_time, b.cancel_penalty, b.cancel_rule_snapshot, b.liability_type," +
                        " b.remark, b.create_time," +
                        " s.id AS schedule_id, s.start_time, s.end_time," +
                        " c.name AS course_name, c.type AS course_type," +
                        " co.real_name AS coach_name, co.avatar_url AS coach_avatar," +
                        " v.name AS venue_name, v.address AS venue_address" +
                        " FROM booking b" +
                        " JOIN course_schedule s ON b.schedule_id = s.id AND s.deleted = 0" +
                        " LEFT JOIN course c ON b.course_id = c.id AND c.deleted = 0" +
                        " LEFT JOIN coach co ON b.coach_id = co.id AND co.deleted = 0" +
                        " LEFT JOIN venue v ON b.venue_id = v.id AND v.deleted = 0" +
                        " WHERE b.id = ? AND b.deleted = 0",
                ps -> ps.setLong(1, id),
                rs -> {
                    if (!rs.next()) {
                        return null;
                    }
                    DetailRow r = new DetailRow();
                    r.userId = rs.getLong("user_id");
                    r.booking = new Booking();
                    r.booking.setId(rs.getLong("id"));
                    r.booking.setOrderNo(rs.getString("order_no"));
                    r.booking.setStatus(rs.getInt("status"));
                    r.booking.setTotalAmount(rs.getBigDecimal("total_amount"));
                    r.booking.setDiscountAmount(rs.getBigDecimal("discount_amount"));
                    r.booking.setPayAmount(rs.getBigDecimal("pay_amount"));
                    long cardId = rs.getLong("card_id");
                    r.booking.setCardId(rs.wasNull() ? null : cardId);
                    long couponId = rs.getLong("user_coupon_id");
                    r.booking.setUserCouponId(rs.wasNull() ? null : couponId);
                    r.booking.setCheckinCode(rs.getString("checkin_code"));
                    r.booking.setCheckinTime(toLocal(rs.getTimestamp("checkin_time")));
                    int checkinType = rs.getInt("checkin_type");
                    r.booking.setCheckinType(rs.wasNull() ? null : checkinType);
                    r.booking.setCheckinReason(rs.getString("checkin_reason"));
                    long checkinBy = rs.getLong("checkin_by");
                    r.booking.setCheckinBy(rs.wasNull() ? null : checkinBy);
                    r.booking.setCancelTime(toLocal(rs.getTimestamp("cancel_time")));
                    r.booking.setCancelPenalty(rs.getBigDecimal("cancel_penalty"));
                    r.snapshot = rs.getString("cancel_rule_snapshot");
                    r.booking.setLiabilityType(rs.getInt("liability_type"));
                    r.booking.setRemark(rs.getString("remark"));
                    r.booking.setCreateTime(toLocal(rs.getTimestamp("create_time")));
                    r.schedule = new BookingDetailVO.ScheduleBrief();
                    r.schedule.setId(String.valueOf(rs.getLong("schedule_id")));
                    r.schedule.setStartTime(toLocal(rs.getTimestamp("start_time")));
                    r.schedule.setEndTime(toLocal(rs.getTimestamp("end_time")));
                    r.schedule.setCourseName(rs.getString("course_name"));
                    r.schedule.setCourseType(rs.getInt("course_type"));
                    r.schedule.setCoachName(rs.getString("coach_name"));
                    r.schedule.setCoachAvatar(rs.getString("coach_avatar"));
                    r.schedule.setVenueName(rs.getString("venue_name"));
                    r.schedule.setVenueAddress(rs.getString("venue_address"));
                    return r;
                });
        if (row == null) {
            throw new BusinessException(1003, "预约记录不存在");
        }
        if (!userId.equals(row.userId)) {
            throw new BusinessException(1002, "无权查看该预约");
        }

        Booking booking = row.booking;
        LocalDateTime now = LocalDateTime.now(clock);
        BookingDetailVO vo = new BookingDetailVO();
        vo.setId(String.valueOf(booking.getId()));
        vo.setOrderNo(booking.getOrderNo());
        vo.setStatus(booking.getStatus());
        vo.setSchedule(row.schedule);
        vo.setTotalAmount(booking.getTotalAmount());
        vo.setDiscountAmount(booking.getDiscountAmount());
        vo.setPayAmount(booking.getPayAmount());
        vo.setCardId(booking.getCardId() == null ? null : String.valueOf(booking.getCardId()));
        vo.setDeductCredits(deductCredits(booking.getCardId()));
        vo.setUserCouponId(booking.getUserCouponId() == null ? null : String.valueOf(booking.getUserCouponId()));
        vo.setCouponName(couponName(booking.getUserCouponId()));
        vo.setPayment(latestPaymentBrief(booking.getId()));
        vo.setCheckinCode(booking.getStatus() != null && booking.getStatus() == 1 ? booking.getCheckinCode() : null);
        vo.setCheckinTime(booking.getCheckinTime());
        vo.setCheckinType(booking.getCheckinType());
        vo.setCheckinReason(booking.getCheckinReason() == null ? "" : booking.getCheckinReason());
        vo.setCheckinBy(booking.getCheckinBy() == null ? null : String.valueOf(booking.getCheckinBy()));
        vo.setCancelTime(booking.getCancelTime());
        vo.setCancelPenalty(booking.getCancelPenalty() == null ? BigDecimal.ZERO : booking.getCancelPenalty());
        vo.setCancelRuleSnapshot(parseSnapshot(row.snapshot));
        vo.setLiabilityType(booking.getLiabilityType());
        vo.setRefund(latestRefundBrief(booking.getId()));
        vo.setRemark(booking.getRemark());
        vo.setCreateTime(booking.getCreateTime());
        boolean canCancel = (booking.getStatus() == 0 || booking.getStatus() == 1)
                && row.schedule.getStartTime() != null && row.schedule.getStartTime().isAfter(now);
        vo.setCanCancel(canCancel);
        vo.setCanReview(booking.getStatus() == 3 && !hasReview(booking.getId()));
        return vo;
    }

    // ------------------------------------------------------------------ cancel

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingCancelVO cancel(Long id, BookingCancelDTO dto) {
        Long userId = currentUserId();
        Booking booking = bookingMapper.selectById(id);
        if (booking == null) {
            throw new BusinessException(1003, "预约记录不存在");
        }
        if (!userId.equals(booking.getUserId())) {
            throw new BusinessException(1002, "无权操作该预约");
        }
        CourseSchedule schedule = scheduleMapper.selectByIdForUpdate(booking.getScheduleId());
        if (schedule == null) {
            throw new BusinessException(1003, "预约记录不存在");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if ((booking.getStatus() != 0 && booking.getStatus() != 1) || !schedule.getStartTime().isAfter(now)) {
            throw new BusinessException(1405, "当前状态不可取消");
        }

        BigDecimal penalty = BigDecimal.ZERO;
        BigDecimal refundAmount = BigDecimal.ZERO;
        int refundCredits = 0;
        boolean couponReturned = false;
        String ruleName = null;
        Integer finalStatus;
        String refundNo = null;
        Integer refundStatus = null;

        if (booking.getStatus() == 0) {
            jdbcTemplate.update(
                    "UPDATE payment_order SET status = 2, close_time = ? " +
                            "WHERE biz_type = 2 AND biz_id = ? AND status = 0", now, booking.getId());
            finalStatus = 2;
            couponReturned = returnCoupon(booking, userId, now);
        } else {
            RuleMatch match = matchRule(booking, schedule, now);
            penalty = match.penalty;
            ruleName = match.name;
            if (penalty.signum() > 0 && !Boolean.TRUE.equals(dto.getConfirmPenalty())) {
                throw new BusinessException(1003,
                        "取消将扣除 " + penalty.setScale(2, RoundingMode.HALF_UP) + " 元，请确认后重试");
            }
            BigDecimal paid = booking.getPayAmount() == null ? BigDecimal.ZERO : booking.getPayAmount();
            refundAmount = paid.subtract(penalty).max(BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP);
            if (match.feeRatio.signum() == 0) {
                refundCredits = returnCard(booking, userId, now, schedule);
                couponReturned = returnCoupon(booking, userId, now);
            }
            if (refundAmount.signum() > 0) {
                PaymentOrder payment = latestPaymentOrder(booking.getId());
                if (payment == null) {
                    throw new BusinessException(1500, "系统内部错误");
                }
                RefundRecord refund = new RefundRecord();
                refund.setRefundNo(OrderNoGenerator.generate("R"));
                refund.setPaymentOrderId(payment.getId());
                refund.setBookingId(booking.getId());
                refund.setUserId(userId);
                refund.setAmount(refundAmount);
                refund.setReason(dto.getReason() == null || dto.getReason().isBlank()
                        ? "用户取消预约" : dto.getReason());
                refund.setStatus(0);
                refund.setChannel(1);
                refund.setCreateTime(now);
                refund.setUpdateTime(now);
                refundRecordMapper.insert(refund);
                refundNo = refund.getRefundNo();
                refundStatus = 0;
                finalStatus = 5;
            } else {
                finalStatus = 2;
            }
        }

        String reason = dto.getReason() == null ? "" : dto.getReason();
        int updated = jdbcTemplate.update(
                "UPDATE booking SET status = ?, cancel_time = ?, cancel_source = 1, cancel_penalty = ?, " +
                        "cancel_reason = ?, liability_type = 0 WHERE id = ? AND status = ?",
                finalStatus, now, penalty, reason, booking.getId(), booking.getStatus());
        if (updated == 0) {
            throw new BusinessException(1208, "系统繁忙，请重试");
        }
        jdbcTemplate.update(
                "UPDATE course_schedule SET booked_count = GREATEST(booked_count - 1, 0) WHERE id = ?",
                booking.getScheduleId());
        Integer bookedAfter = jdbcTemplate.queryForObject(
                "SELECT booked_count FROM course_schedule WHERE id = ?", Integer.class, booking.getScheduleId());
        int expectedAfterCancel = Math.max(schedule.getCapacity()
                - (bookedAfter == null ? 0 : bookedAfter)
                - activeHold(booking.getScheduleId())
                - groupLocked(booking.getScheduleId()), 0);
        scheduleStockService.release(booking.getScheduleId(), expectedAfterCancel);

        BookingCancelVO vo = new BookingCancelVO();
        vo.setBookingId(String.valueOf(booking.getId()));
        vo.setStatus(finalStatus);
        vo.setLiabilityType(0);
        vo.setCancelTime(now);
        vo.setCancelPenalty(penalty);
        vo.setRefundAmount(refundAmount);
        vo.setRefundCredits(refundCredits);
        vo.setCouponReturned(couponReturned);
        vo.setPointsDeducted(0);
        vo.setRefundNo(refundNo);
        vo.setRefundStatus(refundStatus);
        vo.setRuleName(ruleName);
        vo.setWaitlistNotified(false);
        return vo;
    }

    // ------------------------------------------------------------------ qrcode

    @Override
    public BookingQrcodeVO qrcode(Long id) {
        Long userId = currentUserId();
        Booking booking = bookingMapper.selectById(id);
        if (booking == null) {
            throw new BusinessException(1003, "预约记录不存在");
        }
        if (!userId.equals(booking.getUserId())) {
            throw new BusinessException(1002, "无权查看该预约");
        }
        if (booking.getStatus() == null || booking.getStatus() != 1) {
            throw new BusinessException(1405, "当前预约状态不可核销");
        }
        CourseSchedule schedule = scheduleMapper.selectById(booking.getScheduleId());
        if (schedule == null) {
            throw new BusinessException(1003, "预约记录不存在");
        }
        Course course = courseMapper.selectById(booking.getCourseId());

        BookingQrcodeVO vo = new BookingQrcodeVO();
        vo.setBookingId(String.valueOf(booking.getId()));
        vo.setCheckinCode(booking.getCheckinCode());
        vo.setQrContent("classfit://checkin?code=" + booking.getCheckinCode()
                + "&bookingId=" + booking.getId());
        vo.setExpireTime(schedule.getStartTime().plusMinutes(30));
        vo.setStatus(booking.getStatus());
        vo.setCourseName(course == null ? null : course.getName());
        vo.setStartTime(schedule.getStartTime());
        return vo;
    }

    // ------------------------------------------------------------------ helpers

    private Long currentUserId() {
        Long userId = BaseContext.getUserId();
        if (userId == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        return userId;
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
                throw new BusinessException(1401,
                        "未满 " + coupon.getThresholdAmount().stripTrailingZeros().toPlainString() + " 元，该券不可用");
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

    private void checkBookable(CourseSchedule schedule, LocalDateTime now) {
        Integer status = schedule.getStatus();
        if (status == null) {
            throw new BusinessException(1207, "该场次已结束或已取消");
        }
        if (status == 4) {
            throw new BusinessException(1207, "该场次已结束或已取消");
        }
        if (status == 3 || (schedule.getEndTime() != null && !schedule.getEndTime().isAfter(now))) {
            throw new BusinessException(1207, "该场次已结束或已取消");
        }
        if (status == 2) {
            throw new BusinessException(1201, "该场次已约满，可加入候补");
        }
        if (schedule.getSaleTime() != null && now.isBefore(schedule.getSaleTime())) {
            throw new BusinessException(1206, "该场次尚未开售");
        }
        if (status == 0) {
            throw new BusinessException(1206, "该场次尚未开售");
        }
    }

    private Availability evaluateAvailability(CourseSchedule schedule, int remain, LocalDateTime now) {
        Availability availability = new Availability();
        Integer status = schedule.getStatus();
        if (status == null) {
            availability.canBook = false;
            availability.code = 1207;
            availability.msg = "该场次已结束或已取消";
        } else if (status == 4) {
            availability.canBook = false;
            availability.code = 1207;
            availability.msg = "该场次已结束或已取消";
        } else if (status == 3 || (schedule.getEndTime() != null && !schedule.getEndTime().isAfter(now))) {
            availability.canBook = false;
            availability.code = 1207;
            availability.msg = "该场次已结束";
        } else if (now.isBefore(schedule.getSaleTime()) || status == 0) {
            availability.canBook = false;
            availability.code = 1206;
            availability.msg = "该场次将于 " + schedule.getSaleTime() + " 开售";
        } else if (status == 2 || remain <= 0) {
            availability.canBook = false;
            availability.code = 1201;
            availability.msg = "该场次已约满，可加入候补";
        } else {
            availability.canBook = true;
        }
        return availability;
    }

    private void ensureNotBooked(Long userId, Long scheduleId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM booking WHERE user_id = ? AND schedule_id = ? AND deleted = 0 " +
                        "AND status IN (0,1,3,4,5)", Long.class, userId, scheduleId);
        if (count != null && count > 0) {
            throw new BusinessException(1203, "您已预约该场次，请勿重复下单");
        }
    }

    private boolean isFrozen(Long userId, LocalDateTime now) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT freeze_until FROM user WHERE id = ? AND deleted = 0", userId);
        if (rows.isEmpty()) {
            return false;
        }
        LocalDateTime freezeUntil = toLocal((Timestamp) rows.get(0).get("freeze_until"));
        return freezeUntil != null && freezeUntil.isAfter(now);
    }

    private int parseSource(String source) {
        if (source == null || source.isBlank()) {
            return 1;
        }
        switch (source.trim().toLowerCase()) {
            case "miniapp":
                return 1;
            case "web":
                return 2;
            case "agent":
                return 3;
            default:
                throw new BusinessException(1003, "来源参数不合法");
        }
    }

    private void checkRateLimit(Long userId) {
        long minute = Instant.now(clock).getEpochSecond() / 60;
        String key = "risk:booking:" + userId + ":" + minute;
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(key, 61, TimeUnit.SECONDS);
        }
        if (count != null && count > 10) {
            writeRiskLog(userId, "同用户 60 秒内约课超过 10 次");
            throw new BusinessException(1202, "操作过于频繁，请稍后再试");
        }
    }

    private void writeRiskLog(Long userId, String rule) {
        try {
            String ip = "";
            String deviceId = "";
            ServletRequestAttributes attributes =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                ip = request.getRemoteAddr() == null ? "" : request.getRemoteAddr();
                String header = request.getHeader("X-Device-Id");
                deviceId = header == null ? "" : header;
            }
            jdbcTemplate.update(
                    "INSERT INTO risk_log (id, user_id, device_id, ip, action, hit_rule, level, request_path, handle_result) " +
                            "VALUES (?, ?, ?, ?, 'booking', ?, 2, '/booking', 2)",
                    IdWorker.getId(), userId, deviceId, ip, rule);
        } catch (Exception ignored) {
            // 风控日志失败不阻断主流程
        }
    }

    private int expectedStock(CourseSchedule schedule) {
        int capacity = schedule.getCapacity() == null ? 0 : schedule.getCapacity();
        int booked = schedule.getBookedCount() == null ? 0 : schedule.getBookedCount();
        return Math.max(capacity - booked - activeHold(schedule.getId()) - groupLocked(schedule.getId()), 0);
    }

    private int activeHold(Long scheduleId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM waitlist WHERE schedule_id = ? AND deleted = 0 AND status = 1 " +
                        "AND converted_booking_id IS NULL AND expire_at > NOW()", Integer.class, scheduleId);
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

    private int remain(CourseSchedule schedule) {
        Integer stock = scheduleStockService.read(schedule.getId());
        if (stock != null) {
            return stock;
        }
        int capacity = schedule.getCapacity() == null ? 0 : schedule.getCapacity();
        int booked = schedule.getBookedCount() == null ? 0 : schedule.getBookedCount();
        return Math.max(capacity - booked, 0);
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

    private RuleMatch matchRule(Booking booking, CourseSchedule schedule, LocalDateTime now) {
        List<BookingDetailVO.CancelRuleItem> items = parseSnapshot(booking.getCancelRuleSnapshot());
        if (items.isEmpty()) {
            List<CancelRule> rules = cancelRuleMapper.selectList(
                    new LambdaQueryWrapper<CancelRule>().eq(CancelRule::getEnabled, 1)
                            .orderByDesc(CancelRule::getHoursBefore));
            items = new ArrayList<>();
            for (CancelRule rule : rules) {
                BookingDetailVO.CancelRuleItem item = new BookingDetailVO.CancelRuleItem();
                item.setHoursBefore(rule.getHoursBefore());
                item.setFeeRatio(rule.getFeeRatio());
                item.setDeductCredits(rule.getDeductCredits());
                items.add(item);
            }
        }
        long minutes = Duration.between(now, schedule.getStartTime()).toMinutes();
        double hours = minutes / 60.0;
        BookingDetailVO.CancelRuleItem matched = null;
        for (BookingDetailVO.CancelRuleItem item : items) {
            if (item.getHoursBefore() != null && hours >= item.getHoursBefore()) {
                if (matched == null || item.getHoursBefore() > matched.getHoursBefore()) {
                    matched = item;
                }
            }
        }
        if (matched == null) {
            matched = new BookingDetailVO.CancelRuleItem();
            matched.setHoursBefore(0);
            matched.setFeeRatio(BigDecimal.ZERO);
            matched.setDeductCredits(0);
        }
        BigDecimal feeRatio = matched.getFeeRatio() == null ? BigDecimal.ZERO : matched.getFeeRatio();
        BigDecimal total = booking.getTotalAmount() == null ? BigDecimal.ZERO : booking.getTotalAmount();
        BigDecimal paid = booking.getPayAmount() == null ? BigDecimal.ZERO : booking.getPayAmount();
        BigDecimal penalty = total.multiply(feeRatio).setScale(2, RoundingMode.HALF_UP).min(paid);
        RuleMatch match = new RuleMatch();
        match.feeRatio = feeRatio;
        match.penalty = penalty;
        match.name = ruleName(matched.getHoursBefore());
        return match;
    }

    private String ruleName(Integer hoursBefore) {
        List<CancelRule> rules = cancelRuleMapper.selectList(
                new LambdaQueryWrapper<CancelRule>().eq(CancelRule::getEnabled, 1)
                        .eq(CancelRule::getHoursBefore, hoursBefore).last("LIMIT 1"));
        return rules.isEmpty() ? "取消规则" : rules.get(0).getName();
    }

    private int returnCard(Booking booking, Long userId, LocalDateTime now, CourseSchedule schedule) {
        if (booking.getCardId() == null) {
            return 0;
        }
        MembershipCard card = membershipCardMapper.selectById(booking.getCardId());
        if (card == null || !Integer.valueOf(1).equals(card.getType())) {
            return 0;
        }
        int updated = jdbcTemplate.update(
                "UPDATE membership_card SET used_credits = used_credits - 1, version = version + 1 " +
                        "WHERE id = ? AND user_id = ? AND used_credits > 0", card.getId(), userId);
        if (updated == 0) {
            return 0;
        }
        Integer used = jdbcTemplate.queryForObject(
                "SELECT used_credits FROM membership_card WHERE id = ?", Integer.class, card.getId());
        Integer total = jdbcTemplate.queryForObject(
                "SELECT total_credits FROM membership_card WHERE id = ?", Integer.class, card.getId());
        DeductionRecord record = new DeductionRecord();
        record.setUserId(userId);
        record.setCardId(card.getId());
        record.setBookingId(booking.getId());
        record.setType(2);
        record.setCredits(1);
        record.setAmount(BigDecimal.ZERO);
        record.setBalanceCredits((total == null ? 0 : total) - (used == null ? 0 : used));
        record.setRemark("取消预约退次");
        record.setCreateTime(now);
        record.setUpdateTime(now);
        deductionRecordMapper.insert(record);
        return 1;
    }

    private boolean returnCoupon(Booking booking, Long userId, LocalDateTime now) {
        if (booking.getUserCouponId() == null) {
            return false;
        }
        UserCoupon userCoupon = userCouponMapper.selectById(booking.getUserCouponId());
        if (userCoupon == null || !Integer.valueOf(1).equals(userCoupon.getStatus())) {
            return false;
        }
        if (userCoupon.getExpiredAt() != null && !userCoupon.getExpiredAt().isAfter(now)) {
            return false;
        }
        int updated = jdbcTemplate.update(
                "UPDATE user_coupon SET status = 0, used_booking_id = NULL, used_at = NULL " +
                        "WHERE id = ? AND user_id = ? AND status = 1", userCoupon.getId(), userId);
        if (updated > 0) {
            jdbcTemplate.update(
                    "UPDATE coupon SET used_num = GREATEST(used_num - 1, 0) WHERE id = ?",
                    userCoupon.getCouponId());
            return true;
        }
        return false;
    }

    private PaymentOrder latestPaymentOrder(Long bookingId) {
        List<PaymentOrder> list = paymentOrderMapper.selectList(
                new LambdaQueryWrapper<PaymentOrder>()
                        .eq(PaymentOrder::getBizType, 2)
                        .eq(PaymentOrder::getBizId, bookingId)
                        .orderByDesc(PaymentOrder::getId)
                        .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    private BookingDetailVO.PaymentBrief latestPaymentBrief(Long bookingId) {
        PaymentOrder payment = latestPaymentOrder(bookingId);
        if (payment == null) {
            return null;
        }
        BookingDetailVO.PaymentBrief brief = new BookingDetailVO.PaymentBrief();
        brief.setOrderNo(payment.getOrderNo());
        brief.setStatus(payment.getStatus());
        brief.setChannel(payment.getChannel());
        brief.setPayTime(payment.getPayTime());
        return brief;
    }

    private BookingDetailVO.RefundBrief latestRefundBrief(Long bookingId) {
        List<RefundRecord> list = refundRecordMapper.selectList(
                new LambdaQueryWrapper<RefundRecord>()
                        .eq(RefundRecord::getBookingId, bookingId)
                        .orderByDesc(RefundRecord::getId)
                        .last("LIMIT 1"));
        if (list.isEmpty()) {
            return null;
        }
        RefundRecord refund = list.get(0);
        BookingDetailVO.RefundBrief brief = new BookingDetailVO.RefundBrief();
        brief.setRefundNo(refund.getRefundNo());
        brief.setAmount(refund.getAmount());
        brief.setStatus(refund.getStatus());
        return brief;
    }

    private String couponName(Long userCouponId) {
        if (userCouponId == null) {
            return null;
        }
        List<String> names = jdbcTemplate.queryForList(
                "SELECT c.name FROM user_coupon uc JOIN coupon c ON uc.coupon_id = c.id " +
                        "WHERE uc.id = ? AND uc.deleted = 0", String.class, userCouponId);
        return names.isEmpty() ? null : names.get(0);
    }

    private Integer deductCredits(Long cardId) {
        if (cardId == null) {
            return 0;
        }
        MembershipCard card = membershipCardMapper.selectById(cardId);
        return card != null && Integer.valueOf(1).equals(card.getType()) ? 1 : 0;
    }

    private boolean hasReview(Long bookingId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM review WHERE booking_id = ? AND deleted = 0", Long.class, bookingId);
        return count != null && count > 0;
    }

    private List<Integer> parseStatuses(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        List<Integer> list = new ArrayList<>();
        for (String part : status.split(",")) {
            try {
                int value = Integer.parseInt(part.trim());
                if (value < 0 || value > 6) {
                    throw new NumberFormatException();
                }
                list.add(value);
            } catch (NumberFormatException e) {
                throw new BusinessException(1003, "预约状态不合法");
            }
        }
        return list;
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

    private List<BookingDetailVO.CancelRuleItem> parseSnapshot(String snapshot) {
        if (snapshot == null || snapshot.isBlank()) {
            return new ArrayList<>();
        }
        try {
            return objectMapper.readValue(snapshot,
                    new TypeReference<List<BookingDetailVO.CancelRuleItem>>() {
                    });
        } catch (Exception e) {
            return new ArrayList<>();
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

    private LocalDateTime toLocal(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toLocalDateTime();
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

    private static class Availability {
        private boolean canBook;
        private Integer code;
        private String msg;
    }

    private static class RuleMatch {
        private BigDecimal feeRatio = BigDecimal.ZERO;
        private BigDecimal penalty = BigDecimal.ZERO;
        private String name;
    }

    private static class DetailRow {
        private Long userId;
        private Booking booking;
        private BookingDetailVO.ScheduleBrief schedule;
        private String snapshot;
    }
}
