package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 小程序场馆列表项（3.2.1）
 */
@Data
public class VenueListVO {
    private String id;
    private String name;
    private String city;
    private String district;
    private String address;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private String phone;
    private String businessHours;
    private Integer status;
    private BigDecimal distanceKm;
    private Integer courseCount;
}
