package com.classfit.vo;

import lombok.Data;

/**
 * 状态变更通用返回体（场馆/课程/教练上下架与停用接口 4.2.4 / 4.3.4 / 4.4.4 共用）
 */
@Data
public class StatusChangeVO {
    private String id;
    private Integer status;
    private Integer affectedSchedules;
}
