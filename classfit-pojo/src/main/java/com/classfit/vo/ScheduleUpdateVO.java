package com.classfit.vo;

import java.time.LocalDateTime;

import lombok.Data;

/**
 * 编辑场次返回体（4.5.3）
 */
@Data
public class ScheduleUpdateVO {
    private String id;
    private Integer version;
    private Integer capacity;
    private Integer remain;
    private Boolean redisStockSynced;
    private boolean rescheduled;
    private LocalDateTime oldStartTime;
    private LocalDateTime newStartTime;
    private Integer affectedPendingBookings;
    private Integer tightenedBookings;
}
