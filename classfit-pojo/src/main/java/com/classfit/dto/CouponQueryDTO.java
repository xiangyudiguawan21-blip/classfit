package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

public final class CouponQueryDTO {
    private CouponQueryDTO() {}

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class ListQuery extends PageQueryDTO {
        @Min(1) @Max(3)
        private Integer type;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class MyQuery extends ListQuery {
        @Min(0) @Max(2)
        private Integer status;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class AdminQuery extends ListQuery {
        @Min(0) @Max(1)
        private Integer status;
        @Size(max = 50)
        private String keyword;
    }
}
