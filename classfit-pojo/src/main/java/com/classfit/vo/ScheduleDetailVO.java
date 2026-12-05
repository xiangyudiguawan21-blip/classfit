package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 小程序场次详情（3.3.3）
 */
@Data
public class ScheduleDetailVO {
    private String id;
    private String venueId;
    private String venueName;
    private String venueAddress;
    private String courseId;
    private String courseName;
    private Integer courseType;
    private Integer difficulty;
    private Integer durationMinutes;
    private String coachId;
    private String coachName;
    private String coachAvatar;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private LocalDateTime saleTime;
    private Integer capacity;
    private Integer bookedCount;
    private Integer remain;
    private Integer waitlistCount;
    private BigDecimal price;
    private Integer status;
    private Integer myBookingStatus;
    private Integer myWaitlistStatus;
    private LocalDateTime serverTime;
}
