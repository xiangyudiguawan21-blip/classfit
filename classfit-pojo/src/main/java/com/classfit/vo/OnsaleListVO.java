package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 即将开售列表（3.3.2）
 */
@Data
public class OnsaleListVO {
    private String serverTime;
    private Long timestamp;
    private Integer total;
    private List<Item> list;

    @Data
    public static class Item {
        private String id;
        private String courseName;
        private Integer courseType;
        private String coachName;
        private String venueName;
        private LocalDateTime startTime;
        private LocalDateTime saleTime;
        private Long countdownSeconds;
        private Integer capacity;
        private BigDecimal price;
        private Integer status;
    }
}
