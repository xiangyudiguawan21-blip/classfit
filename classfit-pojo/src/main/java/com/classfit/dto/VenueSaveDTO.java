package com.classfit.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class VenueSaveDTO {
    private Long id;

    @NotBlank(message = "场馆名称不能为空")
    @Size(max = 100, message = "场馆名称不能超过100字符")
    private String name;

    @NotBlank(message = "城市不能为空")
    @Size(max = 20, message = "城市不能超过20字符")
    private String city;

    @Size(max = 30, message = "区县不能超过30字符")
    private String district;

    @NotBlank(message = "详细地址不能为空")
    @Size(max = 255, message = "详细地址不能超过255字符")
    private String address;

    @NotNull(message = "经度不能为空")
    @DecimalMin(value = "-180", message = "经度需在 -180~180 之间")
    @DecimalMax(value = "180", message = "经度需在 -180~180 之间")
    private BigDecimal longitude;

    @NotNull(message = "纬度不能为空")
    @DecimalMin(value = "-90", message = "纬度需在 -90~90 之间")
    @DecimalMax(value = "90", message = "纬度需在 -90~90 之间")
    private BigDecimal latitude;

    @Size(max = 20, message = "联系电话不能超过20字符")
    private String phone;

    @Size(max = 100, message = "营业时间不能超过100字符")
    private String businessHours;

    @Size(max = 512, message = "封面地址不能超过512字符")
    private String coverUrl;

    @Size(max = 1000, message = "场馆介绍不能超过1000字符")
    private String description;

    /**
     * 0 停业 / 1 营业，默认 1
     */
    private Integer status;
}
