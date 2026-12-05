package com.classfit.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class UserInfoVO {
    private String id;
    private String phone;
    private String nickname;
    private String realName;
    private String avatarUrl;
    private Integer gender;
    private Integer role;
    private Integer status;
    private Integer points;
    private Integer creditScore;
    private LocalDateTime freezeUntil;
    private String coachId;
    private Integer cardCount;
    private Integer couponCount;
    private Integer unreadCount;
    private LocalDateTime createTime;
}
