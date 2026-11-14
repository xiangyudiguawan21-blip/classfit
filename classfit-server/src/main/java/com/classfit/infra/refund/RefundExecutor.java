package com.classfit.infra.refund;

import java.math.BigDecimal;

public interface RefundExecutor {
    /**
     * 执行退款
     * @param bookingId 预约单ID
     * @param refundAmount 退款金额
     */
    void executeRefund(Long bookingId, BigDecimal refundAmount);
}