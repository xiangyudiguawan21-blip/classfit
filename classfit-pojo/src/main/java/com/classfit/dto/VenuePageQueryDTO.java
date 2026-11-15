package com.classfit.dto;
import lombok.Data;
import lombok.EqualsAndHashCode;
@Data
@EqualsAndHashCode(callSuper = true)
public class VenuePageQueryDTO extends PageQueryDTO {
    private String keyword;
    private String city;
    private Integer status;
}