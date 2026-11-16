package com.classfit.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CoachSaveDTO {
    private Long id;

    // 新增时：传 userId 关联已有账号，或者传 phone 创建新账号
    private Long userId;
    private String phone;

    @NotBlank(message = "教练姓名不能为空")
    private String realName;

    private Integer gender;
    private String avatarUrl;
    private String intro;
    private String specialties;
    private Integer years;
    private Integer status;
}