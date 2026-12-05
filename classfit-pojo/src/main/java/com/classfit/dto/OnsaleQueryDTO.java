package com.classfit.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * 即将开售列表查询（3.3.2）
 */
@Data
public class OnsaleQueryDTO {
    private Long venueId;
    private LocalDate date;
    private Integer type;
    private Integer limit;
    private Integer page;
}
