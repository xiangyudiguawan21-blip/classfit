package com.classfit.dto;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CoachCheckinDTO {
    @Size(min = 8, max = 8, message = "核销凭证无效，请核对后重试")
    private String checkinCode;
    @Positive
    private Long bookingId;
    @Positive
    private Long scheduleId;
    private Integer checkinType;
    @Size(max = 255, message = "补核销原因不能超过255字符")
    private String reason;
}
