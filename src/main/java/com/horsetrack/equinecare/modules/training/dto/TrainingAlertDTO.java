package com.horsetrack.equinecare.modules.training.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TrainingAlertDTO(Long alertId, Integer exceedCount, Integer heartRateBpm, BigDecimal speedKmh,
                               Integer minHeartRate, Integer maxHeartRate, String alertReason, String status,
                               LocalDateTime createdAt, LocalDateTime acknowledgedAt, String acknowledgedBy,
                               LocalDateTime resolvedAt) {
}
