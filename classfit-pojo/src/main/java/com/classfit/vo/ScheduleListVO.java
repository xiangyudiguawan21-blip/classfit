package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 小程序课表列表项（3.3.1）
 */
@Data
public class ScheduleListVO {
    private String id;
    private String venueId;
    private String venueName;
    private String courseId;
    private String courseName;
    private Integer courseType;
    private String coachId;
    private String coachName;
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
}
