package com.classfit.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
public class AdminBookingPageQueryDTO extends PageQueryDTO {
    private String keyword;
    private Long userId;
    private Long scheduleId;
    private String status;
    private LocalDate startDate;
    private LocalDate endDate;
}
