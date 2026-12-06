package com.classfit.vo;

import lombok.Data;
import java.time.LocalDateTime;

public final class AdminMemberVO {
    private AdminMemberVO() {}

    @Data
    public static class Row {
        private Long id;
        private String phone;
        private String nickname;
        private String avatarUrl;
        private Integer role;
        private Integer status;
        private Integer points;
        private Integer creditScore;
        private LocalDateTime freezeUntil;
        private Integer bookingCount;
        private Integer noShowCount;
        private LocalDateTime createTime;
    }

    public record Changed(Long id, int status, LocalDateTime freezeUntil, int creditScore) {}
}
