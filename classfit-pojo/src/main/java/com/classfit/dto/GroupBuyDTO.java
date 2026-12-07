package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;
import lombok.EqualsAndHashCode;

public final class GroupBuyDTO {
    private GroupBuyDTO() {}

    public record Start(@NotNull @Positive Long scheduleId, @Min(2) @Max(5) Integer minMembers,
                        @Positive Long cardId, @Positive Long userCouponId) {}

    public record Join(@Positive Long cardId, @Positive Long userCouponId) {}

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class MyGroups extends PageQueryDTO {
        @Min(0) @Max(2)
        private Integer status;
    }
}
