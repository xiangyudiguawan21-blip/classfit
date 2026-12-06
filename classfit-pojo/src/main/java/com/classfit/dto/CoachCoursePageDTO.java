package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class CoachCoursePageDTO extends PageQueryDTO {
    @Min(0) @Max(3)
    private Integer auditStatus;
    @Min(0) @Max(1)
    private Integer status;
    @Size(max = 50)
    private String keyword;
}
