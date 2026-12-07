package com.horsetrack.equinecare.modules.horse.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record HorseDeletionReasonDTO(@NotBlank @Size(min = 5, max = 1000) String reason) {}
