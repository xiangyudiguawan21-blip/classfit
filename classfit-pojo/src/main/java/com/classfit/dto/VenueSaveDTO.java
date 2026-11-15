package com.classfit.dto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import java.math.BigDecimal;

@Data
public class VenueSaveDTO {
    private Long id;
    @NotBlank(message = "场馆名称不能为空") private String name;
    @NotBlank(message = "城市不能为空") private String city;
    private String district;
    @NotBlank(message = "详细地址不能为空") private String address;
    @NotNull(message = "经度不能为空") private BigDecimal longitude;
    @NotNull(message = "纬度不能为空") private BigDecimal latitude;
    private String phone;
    private String businessHours;
    private String coverUrl;
    private String description;
    private Integer status;
}