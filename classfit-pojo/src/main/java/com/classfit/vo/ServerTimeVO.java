package com.classfit.vo;

import lombok.Builder;
import lombok.Data;

import java.math.BigInteger;

@Data
@Builder
public class ServerTimeVO {
    private String serverTime;
    /** 毫秒时间戳，必须是 JSON 数字（全局 Long->String 只用于 ID） */
    private BigInteger timestamp;
    private String timezone;
    private Integer offsetSeconds;
}
