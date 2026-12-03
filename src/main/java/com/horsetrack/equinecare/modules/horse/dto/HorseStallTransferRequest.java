package com.horsetrack.equinecare.modules.horse.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record HorseStallTransferRequest(
        @NotNull @Positive Integer stallId,
        @Positive Integer groomId,
        @Size(max = 500) String note) {
}
