package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改用户资料（3.1.7）
 */
@Data
public class UserUpdateDTO {
    @Size(min = 1, max = 50, message = "昵称需在 1~50 字符之间")
    private String nickname;

    @Size(max = 255, message = "头像地址不能超过255字符")
    private String avatarUrl;

    @Min(value = 0, message = "性别取值不合法")
    @Max(value = 2, message = "性别取值不合法")
    private Integer gender;
}
