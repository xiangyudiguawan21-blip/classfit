package com.classfit.dto;

import lombok.Data;

/**
 * 候补递补确认（3.6.4）
 */
@Data
public class WaitlistConfirmDTO {
    private Long cardId;

    private Long userCouponId;
}
