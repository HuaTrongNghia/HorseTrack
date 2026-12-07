package com.horsetrack.equinecare.modules.training.dto;

import java.math.BigDecimal;

/** Tổng hợp phiên mô phỏng: tính từ các số đo SESSION khi phiên đã kết thúc */
public record SimulationSummaryDTO(int avgHeartRate, int maxHeartRate, BigDecimal avgSpeed, BigDecimal maxSpeed,
                                   int alertCount, Integer recoveryDurationSeconds, int adjustmentCount, boolean simulated) {
}
