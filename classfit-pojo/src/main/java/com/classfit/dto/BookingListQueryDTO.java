package com.classfit.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 我的预约列表查询（3.4.3）
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class BookingListQueryDTO extends PageQueryDTO {
    /** 状态，多个用逗号分隔：0待支付 1已确认 2已取消 3已完成 4已爽约 5退款中 6已退款 */
    private String status;

    /** upcoming 未开始 / history 已结束 */
    private String type;

    private LocalDate startDate;

    private LocalDate endDate;
}
