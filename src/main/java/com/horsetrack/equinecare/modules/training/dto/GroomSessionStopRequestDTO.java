package com.horsetrack.equinecare.modules.training.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record GroomSessionStopRequestDTO(
        @NotBlank @Size(min = 5, max = 1000) String description,
        @NotBlank @Pattern(regexp = "LOW|MEDIUM|HIGH|CRITICAL") String severity) {}
