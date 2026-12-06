package com.classfit.dto;

import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

public class AdminMemberStatusDTO {
    @Getter @Setter
    @NotNull @Positive
    private Long id;

    @Getter @Setter
    @NotNull @Min(0) @Max(1)
    private Integer status;

    @Getter
    private LocalDateTime freezeUntil;

    @Getter @Setter
    @Min(0)
    private Integer creditScore;

    @Getter @Setter
    @NotBlank @Size(max = 200)
    private String reason;

    private boolean freezeUntilSpecified;

    public void setFreezeUntil(LocalDateTime freezeUntil) {
        this.freezeUntil = freezeUntil;
        freezeUntilSpecified = true;
    }

    public boolean hasFreezeUntil() {
        return freezeUntilSpecified;
    }
}
