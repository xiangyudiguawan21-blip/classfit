package com.classfit.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class CardVO {
    private CardVO() {}

    public record Summary(Long id, String name, Integer type, Integer totalCredits, Integer usedCredits,
                          Integer remainCredits, BigDecimal price, LocalDateTime validFrom, LocalDateTime validUntil,
                          int status, Integer version, LocalDateTime createTime,
                          String paymentOrderNo, LocalDateTime payExpireTime) {}

    public record Detail(Long id, String name, Integer type, Integer totalCredits, Integer usedCredits,
                         Integer remainCredits, BigDecimal price, LocalDateTime validFrom, LocalDateTime validUntil,
                         int status, Integer version, LocalDateTime createTime, List<RecentDeduction> recentDeductions,
                         String paymentOrderNo, LocalDateTime payExpireTime) {}

    public record RecentDeduction(Long id, Integer type, int credits, Long bookingId, String remark,
                                 LocalDateTime createTime) {}

    public record Deduction(Long id, Long cardId, Long bookingId, Integer type, int credits, BigDecimal amount,
                            Integer balanceCredits, String remark, LocalDateTime createTime) {}

    public record Purchase(Long cardId, String cardNo, int cardStatus, int type, String name, int totalCredits,
                           BigDecimal price, String paymentOrderNo, BigDecimal amount, boolean needPay,
                           LocalDateTime payExpireTime) {}
}
