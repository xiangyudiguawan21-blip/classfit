package com.classfit.vo;

import lombok.Data;

@Data
public class UserLoginVO {
    private String token;
    private String userId;
    private Integer role;
    private String nickname;
    private String avatarUrl;
    private Boolean isNewUser;
}
