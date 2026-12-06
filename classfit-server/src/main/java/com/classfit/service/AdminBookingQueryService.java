package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.AdminBookingPageQueryDTO;
import com.classfit.entity.Booking;
import com.classfit.entity.OperationLog;
import com.classfit.entity.PaymentOrder;
import com.classfit.entity.RefundRecord;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.*;
import com.classfit.result.PageResult;
import com.classfit.utils.PageUtil;
import com.classfit.vo.AdminBookingDetailVO;
import com.classfit.vo.AdminBookingPageVO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminBookingQueryService {
    private final AdminBookingMapper adminMapper;
    private final BookingMapper bookings;
    private final CourseScheduleMapper schedules;
    private final CourseMapper courses;
    private final CoachMapper coaches;
    private final VenueMapper venues;
    private final UserMapper users;
    private final PaymentOrderMapper payments;
    private final RefundRecordMapper refunds;
    private final OperationLogMapper logs;
    private final ObjectMapper json;

    public PageResult<AdminBookingPageVO> page(AdminBookingPageQueryDTO dto) {
        var start = dto.getStartDate();
        var end = dto.getEndDate();
        if (start != null && end != null && (end.isBefore(start) || ChronoUnit.DAYS.between(start, end) > 31)) {
            throw new BusinessException(1003, "查询日期跨度过大或起止日期不合法");
        }
        LocalDateTime from = start == null ? null : start.atStartOfDay();
        LocalDateTime until = end == null ? null : end.plusDays(1).atStartOfDay();
        return PageUtil.toPageResult(adminMapper.selectPage(new Page<>(dto.getPage(), dto.getPageSize()),
                dto, parseStatuses(dto.getStatus()), from, until));
    }

    @Transactional(readOnly = true)
    public AdminBookingDetailVO detail(Long id) {
        Booking booking = bookings.selectById(id);
        if (booking == null) {
            throw new BusinessException(1003, "预约不存在");
        }
        var member = users.selectById(booking.getUserId());
        var schedule = schedules.selectById(booking.getScheduleId());
        var course = courses.selectById(booking.getCourseId());
        var coach = coaches.selectById(schedule == null ? booking.getCoachId() : schedule.getCoachId());
        var venue = venues.selectById(booking.getVenueId());
        var memberInfo = new AdminBookingDetailVO.Member(booking.getUserId(), member == null ? null : member.getNickname(),
                member == null ? null : member.getPhone(), member == null ? null : member.getCreditScore());
        var scheduleInfo = new AdminBookingDetailVO.Schedule(booking.getScheduleId(),
                course == null ? null : course.getName(), coach == null ? null : coach.getRealName(),
                venue == null ? null : venue.getName(), schedule == null ? null : schedule.getStartTime(),
                schedule == null ? null : schedule.getEndTime());
        PaymentOrder payment = payments.selectOne(Wrappers.<PaymentOrder>lambdaQuery()
                .eq(PaymentOrder::getBizType, 2).eq(PaymentOrder::getBizId, id)
                .orderByDesc(PaymentOrder::getId).last("LIMIT 1"));
        RefundRecord refund = refunds.selectOne(Wrappers.<RefundRecord>lambdaQuery()
                .eq(RefundRecord::getBookingId, id)
                .orderByDesc(RefundRecord::getCreateTime, RefundRecord::getId).last("LIMIT 1"));
        var paymentInfo = payment == null ? null : new AdminBookingDetailVO.Payment(payment.getOrderNo(),
                payment.getAmount(), payment.getStatus(), payment.getChannel(), payment.getPayTime(), payment.getRefundAmount());
        var refundInfo = refund == null ? null : new AdminBookingDetailVO.Refund(refund.getRefundNo(),
                refund.getAmount(), refund.getStatus(), refund.getReason(), refund.getCreateTime(), refund.getRefundTime());
        var operationLogs = logs.selectList(Wrappers.<OperationLog>lambdaQuery()
                        .eq(OperationLog::getTargetType, "booking").eq(OperationLog::getTargetId, id)
                        .apply("deleted = 0").orderByDesc(OperationLog::getCreateTime, OperationLog::getId))
                .stream().map(log -> new AdminBookingDetailVO.Log(log.getAction(), log.getOperatorId(),
                        log.getOperatorName(), log.getDetail(), log.getCreateTime())).toList();
        return new AdminBookingDetailVO(id, booking.getOrderNo(), booking.getStatus(), memberInfo, scheduleInfo,
                booking.getTotalAmount(), booking.getDiscountAmount(), booking.getPayAmount(), booking.getUserCouponId(),
                booking.getCardId(), booking.getCheckinCode(), booking.getCheckinTime(), booking.getCheckinType(),
                booking.getCheckinReason(), booking.getCheckinBy(), booking.getCancelTime(), booking.getCancelPenalty(),
                snapshot(booking.getCancelRuleSnapshot()), booking.getLiabilityType(), refundInfo,
                booking.getCreateTime(), paymentInfo, operationLogs);
    }

    private List<Integer> parseStatuses(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        try {
            List<Integer> statuses = Arrays.stream(value.split(",", -1))
                    .map(String::strip).map(Integer::valueOf).distinct().toList();
            if (statuses.stream().anyMatch(status -> status < 0 || status > 6)) {
                throw new NumberFormatException();
            }
            return statuses;
        } catch (NumberFormatException ex) {
            throw new BusinessException(1003, "预约状态仅支持 0 到 6");
        }
    }

    private Object snapshot(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return json.readTree(value);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }
}
