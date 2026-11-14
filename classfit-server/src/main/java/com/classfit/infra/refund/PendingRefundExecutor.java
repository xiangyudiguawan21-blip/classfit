package com.classfit.infra.refund;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;

@Slf4j
@Service
public class PendingRefundExecutor implements RefundExecutor {
    @Override
    public void executeRefund(Long bookingId, BigDecimal refundAmount) {
        // A批打桩：只打印日志，不进行真实的支付单和卡券回退
        log.info("【A批打桩】生成退款单成功，挂起处理。预约ID: {}, 金额: {}", bookingId, refundAmount);
    }
}