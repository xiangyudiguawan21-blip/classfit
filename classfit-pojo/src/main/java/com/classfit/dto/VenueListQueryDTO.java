package com.classfit.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 小程序场馆列表查询（3.2.1）
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class VenueListQueryDTO extends PageQueryDTO {
    private String city;
    private String keyword;
    private BigDecimal longitude;
    private BigDecimal latitude;
    /** distance / rating / default */
    private String sortBy;
}
