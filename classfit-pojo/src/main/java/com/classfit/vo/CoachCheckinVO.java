package com.classfit.vo;

import java.time.LocalDateTime;

public record CoachCheckinVO(Long bookingId, Long scheduleId, Long userId, String nickname,
                             int status, int checkinType, String checkinReason, LocalDateTime checkinTime,
                             Long checkinBy, int pointsEarned, String courseName, LocalDateTime startTime) {
}
