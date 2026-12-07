package com.horsetrack.equinecare.modules.training.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrainingSessionDTO implements SimulationFields {
    private Integer sessionId;
    private LocalDateTime sessionDate;
    private String activityType;
    private String status;
    private String notes;
    private Integer assignedToId;
    private String assignedToName;
    private Integer evaluationScore;
    private String evaluationComment;
    private String evaluatedBy;
    private String evaluatedAt;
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
    private Integer phaseNo;   // giai đoạn giáo án chứa ngày tập (null nếu giáo án không chia giai đoạn)
    private String vetCaseCode;
    /** Quản lý CLB hiện nút "Đóng cưỡng chế" (chưa kết thúc và không chờ bác sĩ) */
    private Boolean canForceClose;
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
