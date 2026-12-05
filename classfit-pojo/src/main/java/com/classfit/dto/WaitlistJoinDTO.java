package com.classfit.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 加入候补（3.6.1）
 */
@Data
public class WaitlistJoinDTO {
    @NotNull(message = "场次ID不能为空")
    private Long scheduleId;

    /** 预留：递补确认时默认使用的会员卡 */
    private Long cardId;

    /** 预留：递补确认时默认使用的用户券 */
    private Long userCouponId;
}
