package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class CouponVO {
    private CouponVO() {}

    public record Available(Long id, String name, Integer type, BigDecimal thresholdAmount,
                            BigDecimal discountAmount, BigDecimal discountRatio, int validDays, int perUserLimit,
                            int remainStock, int receivedCount, boolean canReceive, LocalDateTime endTime) {}

    public record Received(Long userCouponId, Long couponId, String name, Integer type,
                           BigDecimal thresholdAmount, BigDecimal discountAmount, int validDays,
                           LocalDateTime expiredAt, LocalDateTime receivedAt, int remainStock) {}

    @Data
    public static class Owned {
        private Long id;
        private Long couponId;
        private String name;
        private Integer type;
        private BigDecimal thresholdAmount;
        private BigDecimal discountAmount;
        private BigDecimal discountRatio;
        private Integer status;
        private LocalDateTime validFrom;
        private LocalDateTime expiredAt;
        private Long usedBookingId;
        private LocalDateTime receivedAt;
    }

    public record Usable(Long scheduleId, BigDecimal totalAmount, List<Discount> usable, List<Unavailable> unusable) {}

    public record Discount(Long userCouponId, String name, int type, BigDecimal discountAmount, BigDecimal payAmount) {}

    public record Unavailable(Long userCouponId, String name, String reason, int code) {}

    public record AdminItem(Long id, String name, Integer type, BigDecimal thresholdAmount, BigDecimal discountAmount,
                            BigDecimal discountRatio, int totalNum, int issuedNum, int usedNum, int perUserLimit,
                            int validDays, int remainStock, int status, int version, LocalDateTime createTime) {}

    public record Created(Long id, String name, boolean redisStockInit) {}

    public record StatusChanged(Long id, int status, int version, int revokedStock) {}
}
