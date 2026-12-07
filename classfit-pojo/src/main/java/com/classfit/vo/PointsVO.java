package com.classfit.vo;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

public final class PointsVO {
    private PointsVO() {}

    public record Balance(int points, boolean todaySigned, int continuousDays, int totalEarned,
                          int totalSpent, int expiringPoints, LocalDateTime serverTime) {}

    public record Signed(boolean signed, int points, int changePoints, int continuousDays, int reward, LocalDate signDate) {}

    public record Exchanged(String exchangeId, String goodsId, int costPoints, int status, int points,
                            String userCouponId, String couponName, LocalDateTime createTime) {}

    public record GoodsCreated(String id, String name, int costPoints, int stock) {}

    @Data
    public static class PointsRecordRow {
        private String id;
        private int type;
        private int changePoints;
        private int balance;
        private String remark;
        private LocalDateTime createTime;
    }

    @Data
    public static class PointsGoodsRow {
        private String id;
        private String name;
        private int costPoints;
        private String couponId;
        private String couponName;
        private int stock;
        private int exchangedNum;
        private int status;
        private LocalDateTime createTime;
    }

    @Data
    public static class ExchangeGoodsRow {
        private String id;
        private String name;
        private int costPoints;
        private String couponId;
        private String couponName;
        private int stock;
        private int status;
        private boolean canExchange;
    }
}
