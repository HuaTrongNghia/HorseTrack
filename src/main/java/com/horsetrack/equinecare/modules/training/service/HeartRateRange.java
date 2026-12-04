package com.horsetrack.equinecare.modules.training.service;

public record HeartRateRange(int min, int max) {
    public static final String HEART_RATE_LOW = "HEART_RATE_LOW";
    public static final String HEART_RATE_HIGH = "HEART_RATE_HIGH";

    public HeartRateRange {
        if (min <= 0 || min >= max) {
            throw new IllegalArgumentException("Ngưỡng nhịp tim dưới phải lớn hơn 0 và nhỏ hơn ngưỡng trên.");
        }
    }

    public static HeartRateRange resolve(Integer min, int max) {
        return new HeartRateRange(min != null ? min : Math.min(60, max - 1), max);
    }

    public String alertReason(int heartRate) {
        if (heartRate < min - 5) return HEART_RATE_LOW;
        if (heartRate > max) return HEART_RATE_HIGH;
        return null;
    }
}
