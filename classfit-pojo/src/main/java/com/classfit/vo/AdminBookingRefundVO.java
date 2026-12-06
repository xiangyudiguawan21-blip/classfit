package com.classfit.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AdminBookingRefundVO(String refundNo, Long bookingId, BigDecimal refundAmount,
                                    int refundCredits, boolean couponReturned, int status, int bookingStatus,
                                    LocalDateTime applyTime, LocalDateTime estimatedArriveTime) {}
