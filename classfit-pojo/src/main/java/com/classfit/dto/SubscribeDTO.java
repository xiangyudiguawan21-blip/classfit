package com.classfit.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 记录订阅消息授权（3.1.10）
 */
@Data
public class SubscribeDTO {
    @NotEmpty(message = "订阅模板不能为空")
    private List<String> templateIds;

    private List<String> results;

    private String scene;
}
