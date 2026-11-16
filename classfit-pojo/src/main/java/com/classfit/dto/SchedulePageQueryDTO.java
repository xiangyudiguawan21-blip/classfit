package com.classfit.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;
import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
public class SchedulePageQueryDTO extends PageQueryDTO {
    private Long venueId;
    private Long courseId;
    private Long coachId;
    private LocalDate date;
    private LocalDate startDate;
    private LocalDate endDate;
    private Integer status;
}