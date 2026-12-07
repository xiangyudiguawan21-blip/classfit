package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.context.BaseContext;
import com.classfit.dto.GroupBuyDTO.Join;
import com.classfit.dto.GroupBuyDTO.MyGroups;
import com.classfit.dto.GroupBuyDTO.Start;
import com.classfit.dto.PageQueryDTO;
import com.classfit.entity.Booking;
import com.classfit.entity.CourseSchedule;
import com.classfit.entity.PaymentOrder;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.GroupBuyQueryMapper;
import com.classfit.mapper.GroupBuyStore;
import com.classfit.mapper.GroupBuyStore.Group;
import com.classfit.mapper.GroupBuyStore.Member;
import com.classfit.mapper.PaymentOrderMapper;
import com.classfit.mapper.UserMapper;
import com.classfit.result.PageResult;
import com.classfit.support.BookingOrderPlacer;
import com.classfit.support.GroupBuyBenefits;
import com.classfit.support.ScheduleCapacity;
import com.classfit.support.ScheduleStockService;
import com.classfit.support.WaitlistPromotionService;
import com.classfit.utils.OrderNoGenerator;
import com.classfit.utils.PageUtil;
import com.classfit.vo.GroupBuyVO.Detail;
import com.classfit.vo.GroupBuyVO.MyGroupRow;
import com.classfit.vo.GroupBuyVO.OpenGroupRow;
import com.classfit.vo.GroupBuyVO.Participation;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GroupBuyService {
    private final GroupBuyStore groups;
    private final GroupBuyQueryMapper queries;
    private final CourseScheduleMapper schedules;
    private final UserMapper users;
    private final PaymentOrderMapper payments;
    private final JdbcTemplate jdbc;
    private final ScheduleCapacity capacity;
    private final ScheduleStockService stock;
    private final WaitlistPromotionService waitlist;
    private final BookingOrderPlacer bookings;
    private final GroupBuyBenefits benefits;
    private final Clock clock;

    @Value("${classfit.group-buy.price-ratio:0.80}")
    private BigDecimal priceRatio;

    public record ConfirmedPayment(LocalDateTime payTime, Booking booking) {}

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Participation start(Start request) {
        long userId = BaseContext.getUserId();
        CourseSchedule schedule = lockSchedule(request.scheduleId());
        LocalDateTime now = LocalDateTime.now(clock);
        requireBookable(schedule, now);
        reserveSeat(schedule, userId, now);
        int minMembers = request.minMembers() == null ? 2 : request.minMembers();
        LocalDateTime deadline = earlier(now.plusHours(2), schedule.getStartTime().minusMinutes(30));
        BigDecimal originPrice = schedule.getPrice();
        BigDecimal groupPrice = originPrice.multiply(priceRatio).setScale(2, RoundingMode.HALF_UP)
                .max(BigDecimal.ZERO).min(originPrice);
        Group group = new Group(IdWorker.getId(), schedule.getId(), userId, originPrice, groupPrice, minMembers, 0, 0, deadline);
        groups.insert(group, OrderNoGenerator.generate("G"), now);
        return addMember(group, schedule, userId, request.cardId(), request.userCouponId(), now);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Participation join(long id, Join request) {
        long userId = BaseContext.getUserId();
        Group reference = requireGroup(id, false);
        CourseSchedule schedule = lockSchedule(reference.scheduleId());
        Group group = requireGroup(id, true);
        LocalDateTime now = LocalDateTime.now(clock);
        if (group.status() == 1) {
            throw new BusinessException(1403, "该团席位已满");
        }
        if (group.status() != 0 || !group.expireTime().isAfter(now) || schedule.getStatus() >= 3) {
            throw new BusinessException(1403, "拼团活动已结束");
        }
        if (group.creatorId() == userId) {
            throw new BusinessException(1003, "您已是团长，请邀请好友参团");
        }
        if (groups.members(id).stream().anyMatch(member -> member.userId() == userId)) {
            throw new BusinessException(1203, "您已参与该团");
        }
        if (group.joinedCount() >= group.minMembers()) {
            throw new BusinessException(1403, "该团席位已满");
        }
        requireBookable(schedule, now);
        reserveSeat(schedule, userId, now);
        return addMember(group, schedule, userId, request.cardId(), request.userCouponId(), now);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ConfirmedPayment confirmPayment(PaymentOrder payment, String transactionNo) {
        Group reference = requireGroup(payment.getBizId(), false);
        CourseSchedule schedule = lockSchedule(reference.scheduleId());
        Group group = requireGroup(payment.getBizId(), true);
        LocalDateTime now = LocalDateTime.now(clock);
        Member member = groups.members(group.id()).stream()
                .filter(candidate -> payment.getId().equals(candidate.paymentOrderId()) && payment.getUserId().equals(candidate.userId()))
                .findFirst().orElse(null);
        if (member != null && member.paid()) {
            throw new BusinessException(1203, "该支付单已支付，请勿重复操作");
        }
        if (member == null || member.status() != 0 || group.status() != 0 || schedule.getStatus() >= 3
                || !group.expireTime().isAfter(now) || !schedule.getStartTime().isAfter(now)
                || member.payExpireTime() == null || now.isAfter(member.payExpireTime())) {
            throw new BusinessException(1404, "支付单状态异常或已超过支付截止时间");
        }
        if (jdbc.update("""
                UPDATE payment_order SET status = 1, transaction_no = ?, pay_time = ?
                WHERE id = ? AND status = 0 AND deleted = 0
                """, transactionNo, now, payment.getId()) != 1) {
            throw new BusinessException(1404, "支付单状态异常，请刷新后重试");
        }
        return new ConfirmedPayment(now, formIfPaid(group, schedule, member.userId(), now, activeMembers(group.id())));
    }

    @Transactional(readOnly = true)
    public Detail detail(long id) {
        long viewer = BaseContext.getUserId();
        Group group = requireGroup(id, false);
        var display = groups.scheduleNames(group.scheduleId());
        List<Member> members = groups.members(id);
        List<com.classfit.vo.GroupBuyVO.Member> rows = members.stream().map(member -> {
            boolean own = member.userId() == viewer;
            return new com.classfit.vo.GroupBuyVO.Member(Long.toString(member.id()), Long.toString(member.userId()),
                    member.nickname(), member.avatarUrl(), member.userId() == group.creatorId(), member.status(),
                    member.paid(), own ? text(member.paymentOrderId()) : null, own ? member.paymentOrderNo() : null,
                    member.payExpireTime(), own ? text(member.bookingId()) : null, member.joinedAt());
        }).toList();
        String bookingId = members.stream().filter(member -> member.userId() == viewer && member.bookingId() != null)
                .map(member -> member.bookingId().toString()).findFirst().orElse(null);
        int paid = (int) members.stream().filter(member -> member.status() < 2 && member.paid()).count();
        int remaining = group.status() == 0
                ? (int) Math.max(0, Duration.between(LocalDateTime.now(clock), group.expireTime()).getSeconds()) : 0;
        return new Detail(Long.toString(group.id()), Long.toString(group.scheduleId()), display.courseName(),
                display.coachName(), display.venueName(), display.startTime(), group.originPrice(), group.groupPrice(),
                group.minMembers(), group.joinedCount(), paid, group.status(), group.expireTime(), remaining, bookingId, rows);
    }

    public PageResult<MyGroupRow> mine(MyGroups query) {
        return PageUtil.toPageResult(queries.selectMine(new Page<>(query.getPage(), query.getPageSize()),
                BaseContext.getUserId(), query.getStatus()));
    }

    public PageResult<OpenGroupRow> openGroups(long scheduleId, PageQueryDTO query) {
        var schedule = schedules.selectById(scheduleId);
        if (schedule == null) {
            throw new BusinessException(1209, "场次不存在");
        }
        if (schedule.getStatus() >= 3) {
            return new PageResult<>(0, 0, List.of());
        }
        return PageUtil.toPageResult(queries.selectOpen(new Page<>(query.getPage(), query.getPageSize()), scheduleId,
                BaseContext.getUserId(), LocalDateTime.now(clock)));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void expire(long id) {
        Group reference = groups.find(id, false);
        if (reference == null || reference.status() != 0) {
            return;
        }
        CourseSchedule schedule = schedules.selectByIdForUpdate(reference.scheduleId());
        Group group = groups.find(id, true);
        if (group == null || group.status() != 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        var live = activeMembers(id);
        var overdue = live.stream().filter(member -> !member.paid() && member.payExpireTime() != null
                && !member.payExpireTime().isAfter(now)).toList();
        boolean disabled = schedule == null || schedule.getStatus() >= 3;
        boolean failed = disabled || !group.expireTime().isAfter(now)
                || overdue.stream().anyMatch(member -> member.userId() == group.creatorId());
        var gone = failed ? live : overdue;
        if (failed || !gone.isEmpty()) {
            closeMembers(group, gone, failed, now, "拼团超时未成团");
            if (!disabled) {
                releaseSeats(schedule, gone.size(), now);
            }
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BigDecimal cancelForSchedule(long scheduleId, LocalDateTime now) {
        BigDecimal amount = BigDecimal.ZERO;
        for (Long id : groups.openForSchedule(scheduleId)) {
            Group group = groups.find(id, false);
            amount = amount.add(closeMembers(group, activeMembers(id), true, now, "场次取消，拼团退款"));
        }
        return amount;
    }

    private Participation addMember(Group group, CourseSchedule schedule, long userId, Long cardId, Long couponId,
                                    LocalDateTime now) {
        LocalDateTime payDeadline = earlier(earlier(now.plusMinutes(15), group.expireTime()), schedule.getStartTime());
        PaymentOrder payment = new PaymentOrder();
        payment.setId(IdWorker.getId());
        payment.setUserId(userId);
        payment.setOrderNo(OrderNoGenerator.generate("P"));
        payment.setBizId(group.id());
        payment.setBizType(3);
        payment.setChannel(1);
        payment.setCreateTime(now);
        long memberId = IdWorker.getId();
        groups.insertMember(memberId, group.id(), userId, payment.getId(), now, payDeadline);
        groups.updateCount(group.id(), group.joinedCount() + 1);
        payment.setAmount(BigDecimal.ZERO);
        payment.setStatus(0);
        payments.insert(payment);
        var charge = benefits.reserve(userId, cardId, couponId, group.groupPrice(), now);
        boolean needPay = charge.amount().signum() > 0;
        payment.setAmount(charge.amount());
        payment.setStatus(needPay ? 0 : 1);
        payment.setPayTime(needPay ? null : now);
        payment.setRemark(charge.remark());
        payments.updateById(payment);

        List<Member> members = activeMembers(group.id());
        Booking booking = needPay ? null : formIfPaid(group, schedule, userId, now, members);
        boolean grouped = booking != null;
        return new Participation(Long.toString(group.id()), Long.toString(memberId), Long.toString(group.scheduleId()),
                group.groupPrice(), group.originPrice(), group.minMembers(), members.size(),
                (int) members.stream().filter(Member::paid).count(), grouped ? 1 : 0, grouped,
                grouped ? booking.getId().toString() : null, grouped ? booking.getOrderNo() : null,
                group.expireTime(), payDeadline, grouped ? 1 : 0, needPay, payment.getId().toString(),
                payment.getOrderNo(), payment.getAmount());
    }

    private Booking formIfPaid(Group group, CourseSchedule schedule, long userId, LocalDateTime now, List<Member> members) {
        if (members.size() != group.minMembers() || members.stream().anyMatch(member -> !member.paid())) {
            return null;
        }
        if (jdbc.update("""
                UPDATE course_schedule SET booked_count = booked_count + ?, version = version + 1
                WHERE id = ? AND booked_count + ? <= capacity AND deleted = 0
                """, members.size(), schedule.getId(), members.size()) != 1) {
            throw new BusinessException(1201, "该场次剩余名额不足");
        }
        Booking ownBooking = null;
        for (Member member : members) {
            var reservation = benefits.reservation(member);
            Booking booking = bookings.confirmGroupBooking(schedule, member.userId(), reservation.cardId(),
                    reservation.userCouponId(), group.groupPrice(), member.amount(), now);
            benefits.bind(member, booking, reservation);
            groups.confirmMember(member.id(), booking.getId());
            if (member.userId() == userId) {
                ownBooking = booking;
            }
        }
        groups.finish(group.id(), 1, now);
        return ownBooking;
    }

    private BigDecimal closeMembers(Group group, List<Member> gone, boolean failed, LocalDateTime now, String reason) {
        BigDecimal total = BigDecimal.ZERO;
        for (Member member : gone) {
            if (member.paid()) {
                benefits.refund(member, now, reason);
                total = total.add(member.amount());
            } else {
                jdbc.update("UPDATE payment_order SET status = 2, close_time = ? WHERE id = ? AND status = 0",
                        now, member.paymentOrderId());
            }
            groups.removeMember(member.id(), member.paid() ? 3 : 2, now);
        }
        for (Member member : gone) {
            benefits.restore(member, now);
        }
        groups.updateCount(group.id(), Math.max(0, group.joinedCount() - gone.size()));
        if (failed) {
            groups.finish(group.id(), 2, now);
        }
        return total;
    }

    private void releaseSeats(CourseSchedule schedule, int released, LocalDateTime now) {
        int publicSeats = released;
        while (publicSeats > 0 && capacity.available(schedule, now) > 0 && waitlist.tryPromote(schedule.getId())) {
            publicSeats--;
        }
        int backToStock = publicSeats;
        int available = capacity.available(schedule, now);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                stock.releaseGroupSeats(schedule.getId(), available, backToStock);
            }
        });
    }

    private List<Member> activeMembers(long id) {
        return groups.members(id).stream().filter(member -> member.status() == 0).toList();
    }

    private void reserveSeat(CourseSchedule schedule, long userId, LocalDateTime now) {
        var user = users.selectById(userId);
        if (user == null || !Integer.valueOf(1).equals(user.getStatus())) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        if (user.getFreezeUntil() != null && user.getFreezeUntil().isAfter(now)) {
            throw new BusinessException(1205, "账号因爽约被冻结");
        }
        Boolean booked = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM booking WHERE user_id = ? AND schedule_id = ? AND active_flag = 1)
                """, Boolean.class, userId, schedule.getId());
        if (Boolean.TRUE.equals(booked) || capacity.hasGroupHold(schedule.getId(), userId, now)) {
            throw new BusinessException(1203, "您已在该场次预约或参与拼团");
        }
        Boolean waitingWithSeat = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM waitlist WHERE user_id = ? AND schedule_id = ? AND deleted = 0
                    AND status = 1 AND converted_booking_id IS NULL AND expire_at > ?)
                """, Boolean.class, userId, schedule.getId(), now);
        if (Boolean.TRUE.equals(waitingWithSeat)) {
            throw new BusinessException(1203, "您已获得该场次候补名额，请先处理");
        }
        int available = capacity.available(schedule, now);
        if (available == 0 || !stock.tryDeduct(schedule.getId(), available)) {
            throw new BusinessException(1201, "该场次剩余名额不足");
        }
    }

    private Group requireGroup(long id, boolean lock) {
        Group group = groups.find(id, lock);
        if (group == null) {
            throw new BusinessException(1003, "拼团不存在");
        }
        return group;
    }

    private CourseSchedule lockSchedule(long id) {
        CourseSchedule schedule = schedules.selectByIdForUpdate(id);
        if (schedule == null) {
            throw new BusinessException(1209, "场次不存在");
        }
        return schedule;
    }

    private void requireBookable(CourseSchedule schedule, LocalDateTime now) {
        if (schedule.getStatus() >= 3 || !schedule.getStartTime().isAfter(now.plusMinutes(30))) {
            throw new BusinessException(1207, "场次不可约或距开课不足 30 分钟");
        }
        if (schedule.getStatus() == 0 || schedule.getSaleTime().isAfter(now)) {
            throw new BusinessException(1206, "该场次尚未开售");
        }
        if (schedule.getStatus() == 2) {
            throw new BusinessException(1201, "该场次剩余名额不足");
        }
    }

    private static LocalDateTime earlier(LocalDateTime a, LocalDateTime b) {
        return a.isBefore(b) ? a : b;
    }

    private static String text(Long id) {
        return id == null ? null : id.toString();
    }
}
