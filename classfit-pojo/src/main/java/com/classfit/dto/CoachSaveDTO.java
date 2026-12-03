package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CoachSaveDTO {
    private Long id;

    // 新增时：传 userId 关联已有账号，或者传 phone 创建新账号
    private Long userId;

    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    /**
     * 新账号初始密码（仅创建新账号时生效），缺省 ClassFit@123；空串视为未传
     */
    private String password;

    @NotBlank(message = "教练姓名不能为空")
    @Size(max = 50, message = "教练姓名不能超过50字符")
    private String realName;

    @Min(value = 0, message = "性别取值不合法")
    @Max(value = 2, message = "性别取值不合法")
    private Integer gender;

    private String avatarUrl;

    @Size(max = 1000, message = "个人简介不能超过1000字符")
    private String intro;

    @Size(max = 100, message = "擅长项目不能超过100字符")
    private String specialties;

    @Min(value = 0, message = "从业年限需在 0~50 之间")
    @Max(value = 50, message = "从业年限需在 0~50 之间")
    private Integer years;

    private Integer status;
}
