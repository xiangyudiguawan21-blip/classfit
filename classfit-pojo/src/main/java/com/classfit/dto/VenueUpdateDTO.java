package com.classfit.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 编辑场馆（4.2.3）：除 id 外全部可选，未传保持原值。
 * 按文档 4.2.4，营业状态只能通过 PUT /admin/venue/status 变更，本 DTO 不接收 status。
 */
@Data
public class VenueUpdateDTO {
    @NotNull(message = "场馆ID不能为空")
    private Long id;

    @Size(max = 100, message = "场馆名称不能超过100字符")
    private String name;

    @Size(max = 20, message = "城市不能超过20字符")
    private String city;

    @Size(max = 30, message = "区县不能超过30字符")
    private String district;

    @Size(max = 255, message = "详细地址不能超过255字符")
    private String address;

    @DecimalMin(value = "-180", message = "经度需在 -180~180 之间")
    @DecimalMax(value = "180", message = "经度需在 -180~180 之间")
    private BigDecimal longitude;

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
}
