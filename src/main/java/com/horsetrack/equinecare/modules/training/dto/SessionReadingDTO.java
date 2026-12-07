package com.horsetrack.equinecare.modules.training.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SessionReadingDTO {
    private Long readingId;
    /** Giờ đo dạng HH:mm */
    private String time;
    private LocalDateTime recordedAt;
    private Integer heartRate;
    private BigDecimal speedKmh;
    private Integer segmentNo;
    private Integer stageNo;
    private Integer subsegmentNo;
    private String segmentLabel;
    private BigDecimal segmentStartM;
    private BigDecimal segmentEndM;
    private Boolean thresholdExceeded;
    private Integer minHeartRate;
    private Integer maxHeartRate;
    private List<String> alertReasons;
    private Boolean simulated;
}
