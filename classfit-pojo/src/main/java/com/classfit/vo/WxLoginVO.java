package com.classfit.vo;

import lombok.Data;

@Data
public class WxLoginVO {
    private String token;
    private String userId;
    private Integer role;
    private Boolean isNewUser;
    private Boolean needBindPhone;
    private String nickname;
    private String avatarUrl;
    private String coachId;
}
