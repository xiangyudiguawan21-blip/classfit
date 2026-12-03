package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 新增场次返回体（4.5.2）
 */
@Data
public class ScheduleSaveVO {
    private String id;
    private Integer status;
    private LocalDateTime saleTime;
    private Integer capacity;
    private BigDecimal price;
    private Boolean redisStockInit;
}
