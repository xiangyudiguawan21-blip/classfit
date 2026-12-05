package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 我的预约列表项（3.4.3）
 */
@Data
public class BookingListVO {
    private String id;
    private String orderNo;
    private String scheduleId;
    private String courseName;
    private Integer courseType;
    private String coachName;
    private String venueName;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer status;
    private BigDecimal payAmount;
    private String checkinCode;
    private Boolean canCancel;
    private Boolean canReview;
    private LocalDateTime createTime;
}
