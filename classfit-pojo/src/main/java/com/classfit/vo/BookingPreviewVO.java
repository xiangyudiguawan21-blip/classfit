package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 约课预结算（3.4.1）
 */
@Data
public class BookingPreviewVO {
    private String scheduleId;
    private BigDecimal totalAmount;
    private BigDecimal cardDeduct;
    private BigDecimal couponDiscount;
    private BigDecimal payAmount;
    private Integer pointsEarned;
    private Integer remain;
    private Boolean canBook;
    private Boolean needPay;
    private Boolean cardUsable;
    private Boolean couponUsable;
    private String cardId;
    private String userCouponId;
    private Integer failCode;
    private String failMsg;
    private List<PriceDetail> priceDetail;

    @Data
    public static class PriceDetail {
        private String name;
        private BigDecimal amount;

        public PriceDetail() {
        }

        public PriceDetail(String name, BigDecimal amount) {
            this.name = name;
            this.amount = amount;
        }
    }
}
