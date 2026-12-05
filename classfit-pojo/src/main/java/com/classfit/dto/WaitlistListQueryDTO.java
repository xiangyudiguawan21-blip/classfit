package com.classfit.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 我的候补列表查询（3.6.2）
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class WaitlistListQueryDTO extends PageQueryDTO {
    /** 状态，多个逗号分隔：0候补中 1已递补 2已取消 3已过期 */
    private String status;
}
