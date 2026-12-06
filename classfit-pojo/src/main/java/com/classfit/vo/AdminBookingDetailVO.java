package com.classfit.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record AdminBookingDetailVO(
        Long id, String orderNo, Integer status, Member user, Schedule schedule,
        BigDecimal totalAmount, BigDecimal discountAmount, BigDecimal payAmount, Long userCouponId, Long cardId,
        String checkinCode, LocalDateTime checkinTime, Integer checkinType, String checkinReason, Long checkinBy,
        LocalDateTime cancelTime, BigDecimal cancelPenalty, Object cancelRuleSnapshot, Integer liabilityType,
        Refund refund, LocalDateTime createTime, Payment payment, List<Log> operationLogs) {

    public record Member(Long id, String nickname, String phone, Integer creditScore) {}
    public record Schedule(Long id, String courseName, String coachName, String venueName,
                           LocalDateTime startTime, LocalDateTime endTime) {}
    public record Payment(String orderNo, BigDecimal amount, Integer status, Integer channel,
                          LocalDateTime payTime, BigDecimal refundAmount) {}
    public record Refund(String refundNo, BigDecimal amount, Integer status, String reason,
                         LocalDateTime applyTime, LocalDateTime refundTime) {}
    public record Log(String action, Long operatorId, String operatorName, String detail, LocalDateTime createTime) {}
}
