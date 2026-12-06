package com.classfit.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class CardListQueryDTO extends PageQueryDTO {
    private String status;
}
