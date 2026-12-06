package com.classfit.support;

import com.classfit.exception.BusinessException;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class CouponPricing {
    private CouponPricing() {}

    public static BigDecimal bookingDiscount(int type, BigDecimal threshold, BigDecimal fixed, BigDecimal ratio,
                                             BigDecimal amount) {
        if (type != 1 && type != 2) {
            throw new BusinessException(1401, "该券不适用于约课");
        }
        return discount(type, threshold, fixed, ratio, amount);
    }

    public static BigDecimal discount(int type, BigDecimal threshold, BigDecimal fixed, BigDecimal ratio,
                                      BigDecimal amount) {
        if (threshold != null && amount.compareTo(threshold) < 0) {
            throw new BusinessException(1401, "未达门槛 " + threshold.stripTrailingZeros().toPlainString() + " 元");
        }
        if (type == 2) {
            BigDecimal discount = BigDecimal.ONE.subtract(ratio == null ? BigDecimal.ONE : ratio).multiply(amount);
            return discount.setScale(2, RoundingMode.HALF_UP).min(amount);
        }
        return (fixed == null ? BigDecimal.ZERO : fixed).min(amount);
    }
}
