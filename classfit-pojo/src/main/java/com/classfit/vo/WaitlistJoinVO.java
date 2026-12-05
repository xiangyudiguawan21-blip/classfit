package com.classfit.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 加入候补返回（3.6.1）
 */
@Data
public class WaitlistJoinVO {
    private String waitlistId;
    private String scheduleId;
    private Integer position;
    private Integer waitlistCount;
    private Integer status;
    private LocalDateTime expireAt;
    private LocalDateTime createTime;
}
