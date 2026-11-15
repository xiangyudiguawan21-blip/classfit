package com.classfit.vo;
import lombok.Data;
import java.time.LocalDateTime;
@Data
public class VenuePageVO {
    private String id;
    private String name;
    private String city;
    private String district;
    private String address;
    private String phone;
    private String businessHours;
    private Integer status;
    private Integer courseCount;
    private Integer scheduleCount;
    private LocalDateTime createTime;
}