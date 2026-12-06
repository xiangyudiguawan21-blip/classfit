package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class AdminBookingPageVO {
    private Long id;
    private String orderNo;
    private Long userId;
    private String nickname;
    private String phone;
    private Long scheduleId;
    private String courseName;
    private String coachName;
    private String venueName;
    private LocalDateTime startTime;
    private Integer status;
    private BigDecimal payAmount;
    private LocalDateTime checkinTime;
    private LocalDateTime createTime;
    private Integer refundStatus;
}
