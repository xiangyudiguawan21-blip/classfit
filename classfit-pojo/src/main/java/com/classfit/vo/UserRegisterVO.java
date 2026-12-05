package com.classfit.vo;

import lombok.Data;

@Data
public class UserRegisterVO {
    private String userId;
    private String nickname;
    private Integer role;
    private String token;
}
