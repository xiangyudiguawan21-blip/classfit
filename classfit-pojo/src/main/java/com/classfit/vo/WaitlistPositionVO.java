package com.classfit.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 查询候补排位（3.6.3）
 */
@Data
public class WaitlistPositionVO {
    private String scheduleId;
    private String waitlistId;
    private Integer position;
    private Integer waitlistCount;
    private Integer status;
    private LocalDateTime expireAt;
    private Integer remain;
    private LocalDateTime serverTime;
    private LocalDateTime updatedAt;
}
