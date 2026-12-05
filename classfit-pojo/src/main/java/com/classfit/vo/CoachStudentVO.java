package com.classfit.vo;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class CoachStudentVO {
    private Long bookingId;
    private Long userId;
    private String nickname;
    private String avatarUrl;
    private String phone;
    private Integer status;
    private String checkinCode;
    private LocalDateTime checkinTime;
    private Boolean isNewUser;
    private LocalDateTime bookingTime;

}
