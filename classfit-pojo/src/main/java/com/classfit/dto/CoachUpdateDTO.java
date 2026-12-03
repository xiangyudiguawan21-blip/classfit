package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 编辑教练（4.4.3）：除 id 外全部可选，未传保持原值。
 */
@Data
public class CoachUpdateDTO {
    @NotNull(message = "教练ID不能为空")
    private Long id;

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

    /**
     * 0 停用 / 1 在岗；停用时联动取消未开售/可约场次
     */
    private Integer status;
}
