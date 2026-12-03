package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 场次状态变更返回体（4.5.4）
 */
@Data
public class ScheduleStatusVO {
    private String id;
    private Integer status;
    private Integer version;
    private Integer affectedBookings;
    private Integer affectedWaitlists;
    private BigDecimal refundAmount;
}
