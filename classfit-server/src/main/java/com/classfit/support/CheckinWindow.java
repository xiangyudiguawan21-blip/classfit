package com.classfit.support;

import java.time.LocalDateTime;

public final class CheckinWindow {
    private static final int REGULAR_MINUTES = 30;
    private static final int MAKEUP_HOURS = 24;

    private CheckinWindow() {}

    public static LocalDateTime opensAt(LocalDateTime start) {
        return start.minusMinutes(REGULAR_MINUTES);
    }

    public static LocalDateTime regularEndsAt(LocalDateTime start) {
        return start.plusMinutes(REGULAR_MINUTES);
    }

    public static LocalDateTime makeupEndsAt(LocalDateTime start) {
        return regularEndsAt(start).plusHours(MAKEUP_HOURS);
    }

    public static LocalDateTime noShowStartCutoff(LocalDateTime now) {
        return now.minusHours(MAKEUP_HOURS).minusMinutes(REGULAR_MINUTES);
    }
}
