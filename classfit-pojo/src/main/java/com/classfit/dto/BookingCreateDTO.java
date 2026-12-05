package com.classfit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 提交约课订单（3.4.2）
 */
@Data
public class BookingCreateDTO {
    @NotNull(message = "场次ID不能为空")
    private Long scheduleId;

    private Long cardId;

    private Long userCouponId;

    @Size(max = 100, message = "备注不能超过100字符")
    private String remark;

    /** miniapp / web / agent，缺省 miniapp */
    private String source;

    /** source=agent 时必传 */
    private String agentSessionId;
}
