package com.classfit.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 我的候补列表项（3.6.2）
 */
@Data
public class WaitlistPageVO {
    private String id;
    private String scheduleId;
    private String courseName;
    private String coachName;
    private String venueName;
    private LocalDateTime startTime;
    private Integer status;
    private Integer position;
    private Integer waitlistCount;
    private LocalDateTime expireAt;
    private String convertedBookingId;
    private LocalDateTime createTime;
}
