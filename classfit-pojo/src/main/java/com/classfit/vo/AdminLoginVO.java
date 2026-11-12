package com.classfit.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AdminLoginVO {
    private String token;
    private String adminId;
    private String nickname;
    private Integer role;
    private String terminal;
    private String expireTime;
}