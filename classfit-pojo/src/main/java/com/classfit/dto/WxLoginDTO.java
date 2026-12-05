package com.classfit.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 微信小程序登录（3.1.3）
 */
@Data
public class WxLoginDTO {
    @NotBlank(message = "登录凭证不能为空")
    private String code;

    private String nickname;
    private String avatarUrl;
    private String deviceId;
}
