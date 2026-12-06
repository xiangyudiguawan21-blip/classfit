package com.classfit.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record CancelRuleVO(Long id, String name, int hoursBefore, BigDecimal feeRatio,
                           boolean deductCredits, int sort, boolean enabled) {

    public record Listing(List<CancelRuleVO> list, LocalDateTime updatedAt) {}

    public record Saved(int saved, int enabledCount, LocalDateTime effectiveTime) {}
}
