package com.classfit.vo;

import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class CoachPageVO {
    private String id;
    private String userId;
    private String realName;
    private String phone;
    private Integer gender;
    private String avatarUrl;
    private String specialties;
    private Integer years;
    private BigDecimal rating;
    private Integer status;
    private Integer scheduleCount;
    private LocalDateTime createTime;
}