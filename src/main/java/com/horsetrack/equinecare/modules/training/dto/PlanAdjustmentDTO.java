package com.horsetrack.equinecare.modules.training.dto;

import java.time.LocalDateTime;

public record PlanAdjustmentDTO(Long adjustmentId, String adjustedBy, LocalDateTime adjustedAt, String reason, String changes) {
}
