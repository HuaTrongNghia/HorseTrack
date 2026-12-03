package com.horsetrack.equinecare.modules.training.dto;

import jakarta.validation.constraints.Size;

import java.util.List;

public record TrainingPlanGuideRequestDTO(
        @Size(max = 1000) String customSummary,
        @Size(max = 15) List<@Size(max = 300) String> customSteps
) {}
