package com.horsetrack.equinecare.modules.tournament.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

@Data
public class OwnerRaceDecisionDTO {

    public enum Action {
        KEEP, CHANGE, CANCEL
    }

    @NotNull(message = "Phải chọn KEEP, CHANGE hoặc CANCEL")
    private Action action;

    @Positive
    private Integer horseId;
}
