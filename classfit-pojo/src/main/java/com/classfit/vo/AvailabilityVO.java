package com.classfit.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 场次实时余量（3.3.4）
 */
@Data
public class AvailabilityVO {
    private String scheduleId;
    private Integer status;
    private Integer capacity;
    private Integer bookedCount;
    private Integer remain;
    private Integer waitlistCount;
    private LocalDateTime saleTime;
    private LocalDateTime serverTime;
    private Boolean canBook;
    /** NOT_ONSALE / SOLD_OUT / ENDED / CANCELLED / FROZEN */
    private String reason;
    private String myBookingId;
    private String myWaitlistId;
    private Integer myPosition;
    private LocalDateTime waitlistExpireAt;
}
