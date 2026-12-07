package com.horsetrack.equinecare.modules.training.dto;

import lombok.*;
import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrainingSessionLogDTO implements SimulationFields {
    private Integer sessionId;
    private LocalDateTime sessionDate;
    private String activityType;
    private String status;
    private String notes;
    private String assignedToName;
    private Integer evaluationScore;
    private String evaluationComment;
    private String evaluatedBy;
    private String evaluatedAt;
    private String planName;
    private Boolean late;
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
