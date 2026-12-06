package com.classfit.support;

import java.time.LocalDateTime;

public final class CardPaymentWindow {
    private static final int MINUTES = 15;

    private CardPaymentWindow() {}

    public static LocalDateTime expiresAt(LocalDateTime createdAt) {
        return createdAt.plusMinutes(MINUTES);
    }

    public static LocalDateTime cutoff(LocalDateTime now) {
        return now.minusMinutes(MINUTES);
    }
}
