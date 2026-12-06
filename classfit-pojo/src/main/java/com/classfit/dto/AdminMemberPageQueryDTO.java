package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class AdminMemberPageQueryDTO extends PageQueryDTO {
    @Size(max = 100)
    private String keyword;
    @Min(0) @Max(2)
    private Integer role;
    @Min(0) @Max(1)
    private Integer status;
}
