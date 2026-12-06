package com.classfit.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
public class CardDeductionsQueryDTO extends PageQueryDTO {
    private Long cardId;
    private String type;
    private LocalDate startDate;
    private LocalDate endDate;
}
