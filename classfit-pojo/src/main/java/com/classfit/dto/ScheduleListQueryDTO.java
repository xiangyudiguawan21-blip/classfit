package com.classfit.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 小程序课表列表查询（3.3.1）
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ScheduleListQueryDTO extends PageQueryDTO {
    private Long venueId;
    private Long courseId;
    private Long coachId;
    private LocalDate date;
    private LocalDate startDate;
    private LocalDate endDate;
    private Integer type;
    private Integer status;
}
