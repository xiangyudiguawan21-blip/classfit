package com.classfit.vo;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class CoachScheduleVO {
    private Long scheduleId;
    private String courseName;
    private Integer courseType;
    private String venueName;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer capacity;
    private Integer bookedCount;
    private Integer checkedInCount;
    private Integer status;
    private LocalDateTime checkinStartTime;
    private LocalDateTime regularCheckinEndTime;
    private LocalDateTime makeupDeadline;
}
