package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

@Data
public class AdminRiskPageQueryDTO {
    @Pattern(regexp = "[0-9]{1,20}", message = "userId 应为数字 ID")
    private String userId;
    @Size(max = 45)
    private String ip;
    @Size(max = 64)
    private String deviceId;
    @Size(max = 30)
    private String action;
    @Min(1)
    @Max(3)
    private Integer level;
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
    @Min(1)
    private int page = 1;
    @Min(1)
    @Max(100)
    private int pageSize = 20;
}
