package com.horsetrack.equinecare.modules.training.dto;

import lombok.*;
import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrainerScheduleDTO implements SimulationFields {
    private Integer sessionId;
    private LocalDateTime sessionDate;
    private String activityType;
    private String status;
    private String planName;
    private String planType;
    private String trackType;
    private String staffGuide;
    private java.util.List<String> steps;
    private String horseName;
    private String stallZone;
    private Integer evaluationScore;
    private String evaluationComment;
    private String evaluatedBy;
    private String evaluatedAt;
    private String notes;
    private Integer minHeartRate;
    private Integer maxHeartRate;
    private java.math.BigDecimal maxSpeedKmh;
    private java.math.BigDecimal totalDistanceM;
    private java.math.BigDecimal targetSpeedKmh;
    private java.util.List<com.horsetrack.equinecare.modules.training.service.SessionDistanceTracking.Segment> segments;
    private String monitoringStatus;
    private LocalDateTime startedAt;
    private LocalDateTime pausedAt;
    private String pausedReason;
    private java.util.List<SessionReadingDTO> readings;
    private java.util.List<SessionReadingDTO> recovery;
    private String vetCaseCode;
    private Boolean canGroomStop;
    private String stoppedBy;
    private String stopCaseCode;
    private Boolean simulated;
    private Integer consecutiveExceedCount;
    private java.math.BigDecimal distanceCoveredM;
    private LocalDateTime trainerDeadline;
    private Boolean trainerOverdue;
    private String recoveryState;
    private Integer recoveryDurationSeconds;
    private java.util.List<TrainingAlertDTO> alerts;
    private java.util.List<PlanAdjustmentDTO> adjustments;
    private SimulationSummaryDTO summary;
}
