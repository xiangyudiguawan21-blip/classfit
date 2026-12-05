package com.classfit.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 预约核销二维码（3.4.6）
 */
@Data
public class BookingQrcodeVO {
    private String bookingId;
    private String checkinCode;
    private String qrContent;
    private LocalDateTime expireTime;
    private Integer status;
    private String courseName;
    private LocalDateTime startTime;
}
