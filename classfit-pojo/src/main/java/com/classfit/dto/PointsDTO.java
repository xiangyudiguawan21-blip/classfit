package com.classfit.dto;

import jakarta.validation.constraints.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

public final class PointsDTO {
    private PointsDTO() {}

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class Records extends PageQueryDTO {
        @Min(1) @Max(6)
        private Integer type;
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate startDate;
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate endDate;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class GoodsQuery extends PageQueryDTO {
        @Min(0) @Max(1)
        private Integer status;
        @Size(max = 100)
        private String keyword;
    }

    public record ExchangeRequest(@NotBlank @Pattern(regexp = "[1-9][0-9]{0,18}") String goodsId) {}

    public record CreateGoods(@NotBlank @Size(max = 100) String name,
                              @NotNull @Min(1) @Max(100000) Integer costPoints,
                              @NotBlank @Pattern(regexp = "[1-9][0-9]{0,18}") String couponId,
                              @NotNull @Min(0) @Max(100000) Integer stock, @Min(0) @Max(1) Integer status) {}

    public record EditGoods(@NotBlank @Pattern(regexp = "[1-9][0-9]{0,18}") String id,
                            @Size(max = 100) String name, @Min(1) @Max(100000) Integer costPoints,
                            @Pattern(regexp = "[1-9][0-9]{0,18}") String couponId,
                            @Min(0) @Max(100000) Integer stock, @Min(0) @Max(1) Integer status) {}
}
