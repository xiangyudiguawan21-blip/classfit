package com.classfit.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 取消候补（3.6.5）
 */
@Data
public class WaitlistCancelVO {
    private String waitlistId;
    private Integer status;
    private LocalDateTime cancelTime;
    private Boolean nextWaitlistNotified;
}
