package com.classfit.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 模拟支付（3.5.1）
 */
@Data
public class MockPayDTO {
    @NotBlank(message = "支付单号不能为空")
    private String orderNo;

    /** 1 模拟支付（默认）2 微信支付（预留，返回 1501） */
    private Integer channel;

    /** success（默认）/ fail，用于联调失败分支 */
    private String mockResult;
}
