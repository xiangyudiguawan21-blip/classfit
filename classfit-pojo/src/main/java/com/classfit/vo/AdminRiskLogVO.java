package com.classfit.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AdminRiskLogVO {
    private String id;
    private String userId;

    private String nickname;
    private String deviceId;
    private String ip;
    private String action;
    private String hitRule;
    private Integer level;
    private String requestPath;
    private LocalDateTime createTime;
    private Boolean frozen;
    private LocalDateTime freezeUntil;
}
