package com.classfit.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class NotificationListQueryDTO extends PageQueryDTO {
    private String type;
    private Boolean isRead;
}
