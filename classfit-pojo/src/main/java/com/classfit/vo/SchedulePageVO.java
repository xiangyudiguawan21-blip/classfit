package com.classfit.vo;

import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class SchedulePageVO {
    private String id;
    private String venueId;
    private String venueName;
    private String courseId;
    private String courseName;
    private String coachId;
    private String coachName;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private LocalDateTime saleTime;
    private Integer capacity;
    private Integer bookedCount;
    private Integer waitlistCount;
    private BigDecimal price;
    private Integer status;
    private Integer version;
    private LocalDateTime createTime;
}