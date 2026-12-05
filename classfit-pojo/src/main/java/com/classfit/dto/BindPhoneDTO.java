package com.classfit.dto;

import lombok.Data;

/**
 * 绑定手机号（3.1.4）
 */
@Data
public class BindPhoneDTO {
    private String code;
    private String phone;
    private String smsCode;
}
