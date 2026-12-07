package com.horsetrack.equinecare.modules.training.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Các trường mô phỏng nhịp tim dùng chung cho chi tiết giáo án, lịch tập của Groom và kết quả tập của chủ ngựa */
public interface SimulationFields {
    void setCanGroomStop(Boolean canGroomStop);
    void setStoppedBy(String stoppedBy);
    void setStopCaseCode(String stopCaseCode);
    void setSimulated(Boolean simulated);
    void setConsecutiveExceedCount(Integer consecutiveExceedCount);
    void setDistanceCoveredM(BigDecimal distanceCoveredM);
    void setTrainerDeadline(LocalDateTime trainerDeadline);
    void setTrainerOverdue(Boolean trainerOverdue);
    void setRecoveryState(String recoveryState);
    void setRecoveryDurationSeconds(Integer recoveryDurationSeconds);
    void setAlerts(List<TrainingAlertDTO> alerts);
    void setAdjustments(List<PlanAdjustmentDTO> adjustments);
    void setSummary(SimulationSummaryDTO summary);
}
