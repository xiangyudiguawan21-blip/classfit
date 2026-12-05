package com.classfit.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ServerTimeVO {
    private String serverTime;
    private Long timestamp;
    private String timezone;
    private Integer offsetSeconds;
}
