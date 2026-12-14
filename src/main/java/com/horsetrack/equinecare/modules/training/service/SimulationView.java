package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.modules.training.dto.PlanAdjustmentDTO;
import com.horsetrack.equinecare.modules.training.dto.SimulationFields;
import com.horsetrack.equinecare.modules.training.dto.TrainingAlertDTO;
import com.horsetrack.equinecare.modules.training.entity.SessionReading;
import com.horsetrack.equinecare.modules.training.entity.TrainingAlert;
import com.horsetrack.equinecare.modules.training.entity.TrainingPlanAdjustment;
import com.horsetrack.equinecare.modules.training.entity.TrainingSession;
import com.horsetrack.equinecare.modules.training.repository.TrainingAlertRepository;
import com.horsetrack.equinecare.modules.training.repository.TrainingPlanAdjustmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Đọc cảnh báo, điều chỉnh, hạn HLV và tổng hợp của các phiên mô phỏng (một truy vấn cho mỗi loại) */
@Component
@RequiredArgsConstructor
public class SimulationView {
    private static final Set<String> FINISHED = Set.of("COMPLETED", "STOPPED");

    private final TrainingAlertRepository alertRepository;
    private final TrainingPlanAdjustmentRepository adjustmentRepository;

    @Value("${app.training.trainer-response-minutes:10}")
    private int trainerResponseMinutes = 10;

    public final class Batch {
        private final Map<Integer, List<TrainingAlert>> alerts;
        private final Map<Integer, List<TrainingPlanAdjustment>> adjustments;

        private Batch(Map<Integer, List<TrainingAlert>> alerts, Map<Integer, List<TrainingPlanAdjustment>> adjustments) {
            this.alerts = alerts;
            this.adjustments = adjustments;
        }

        public void fill(SimulationFields dto, TrainingSession session, List<SessionReading> readings) {
            dto.setStoppedBy(session.getStoppedBy());
            dto.setStopCaseCode(session.getStopCaseCode());
            dto.setCanGroomStop(false);
            if (!SimulationRules.isSimulated(session)) return;
            List<TrainingAlert> sessionAlerts = alerts.getOrDefault(session.getSessionId(), List.of());
            List<TrainingPlanAdjustment> sessionAdjustments = adjustments.getOrDefault(session.getSessionId(), List.of());
            dto.setSimulated(true);
            dto.setConsecutiveExceedCount(session.getConsecutiveExceedCount() == null ? 0 : session.getConsecutiveExceedCount());
            dto.setDistanceCoveredM(SimulationRules.covered(session));
            dto.setTrainerDeadline(trainerDeadline(session));
            boolean overdue = isTrainerOverdue(session, sessionAlerts);
            dto.setTrainerOverdue(overdue);
            var horse = session.getTrainingPlan() == null ? null : session.getTrainingPlan().getHorse();
            dto.setCanGroomStop(overdue && horse != null && !Boolean.TRUE.equals(horse.getIsLocked()));
            dto.setRecoveryState(session.getRecoveryState());
            dto.setRecoveryDurationSeconds(session.getRecoveryDurationSeconds());
            dto.setAlerts(sessionAlerts.stream().map(SimulationView::toDto).toList());
            dto.setAdjustments(sessionAdjustments.stream().map(SimulationView::toDto).toList());
            dto.setSummary(FINISHED.contains(String.valueOf(session.getStatus()).toUpperCase())
                    ? SimulationRules.summary(session, readings, sessionAlerts.size(), sessionAdjustments.size()) : null);
        }
    }

    public Batch load(Collection<TrainingSession> sessions) {
        List<Integer> ids = sessions.stream().filter(SimulationRules::isSimulated).map(TrainingSession::getSessionId).toList();
        Map<Integer, List<TrainingAlert>> alerts = new HashMap<>();
        Map<Integer, List<TrainingPlanAdjustment>> adjustments = new HashMap<>();
        if (!ids.isEmpty()) {
            for (TrainingAlert a : alertRepository.findBySession_SessionIdInOrderByAlertIdAsc(ids)) {
                alerts.computeIfAbsent(a.getSession().getSessionId(), k -> new java.util.ArrayList<>()).add(a);
            }
            for (TrainingPlanAdjustment a : adjustmentRepository.findBySession_SessionIdInOrderByAdjustmentIdAsc(ids)) {
                adjustments.computeIfAbsent(a.getSession().getSessionId(), k -> new java.util.ArrayList<>()).add(a);
            }
        }
        return new Batch(alerts, adjustments);
    }

    public LocalDateTime trainerDeadline(TrainingSession session) {
        if (!SimulationRules.isSimulated(session) || session.getPausedAt() == null
                || !TrainingPlanActivator.SESSION_PAUSED_PENDING_TRAINER.equalsIgnoreCase(session.getStatus())) return null;
        return session.getPausedAt().plusMinutes(trainerResponseMinutes);
    }

    public boolean isTrainerOverdue(TrainingSession session, List<TrainingAlert> alerts) {
        // BR_F2.2_08: Chỉ tính quá hạn khi cảnh báo vẫn chưa được xác nhận, mặc định 10 phút từ lúc dừng.
        LocalDateTime deadline = trainerDeadline(session);
        return deadline != null && LocalDateTime.now().isAfter(deadline)
                && alerts.stream().anyMatch(a -> TrainingAlert.UNSEEN.equals(a.getStatus()));
    }

    public boolean isTrainerOverdue(TrainingSession session) {
        if (trainerDeadline(session) == null) return false;
        return isTrainerOverdue(session, alertRepository.findBySession_SessionIdOrderByAlertIdAsc(session.getSessionId()));
    }

    public java.util.Optional<TrainingAlert> latestOpenAlert(TrainingSession session) {
        List<TrainingAlert> alerts = alertRepository.findBySession_SessionIdOrderByAlertIdAsc(session.getSessionId());
        return alerts.reversed().stream().filter(a -> !TrainingAlert.RESOLVED.equals(a.getStatus())).findFirst();
    }

    public String overdueDescription(TrainingSession session, String description) {
        var alert = latestOpenAlert(session).orElse(null);
        return description + " | HLV chưa phản hồi, gửi cho bác sĩ thú y (buổi tập #" + session.getSessionId()
                + (alert == null ? "" : ", nhịp tim " + alert.getHeartRateBpm() + " bpm, tốc độ "
                + alert.getSpeedKmh().stripTrailingZeros().toPlainString() + " km/h lúc vượt ngưỡng, ngưỡng "
                + alert.getMinHeartRate() + "–" + alert.getMaxHeartRate() + " bpm") + ")";
    }

    public int responseMinutes() {
        return trainerResponseMinutes;
    }

    private static TrainingAlertDTO toDto(TrainingAlert a) {
        return new TrainingAlertDTO(a.getAlertId(), a.getExceedCount(), a.getHeartRateBpm(), a.getSpeedKmh(),
                a.getMinHeartRate(), a.getMaxHeartRate(), a.getAlertReason(), a.getStatus(), a.getCreatedAt(),
                a.getAcknowledgedAt(), a.getAcknowledgedBy() != null ? a.getAcknowledgedBy().getFullName() : null, a.getResolvedAt());
    }

    private static PlanAdjustmentDTO toDto(TrainingPlanAdjustment a) {
        return new PlanAdjustmentDTO(a.getAdjustmentId(), a.getAdjustedBy() != null ? a.getAdjustedBy().getFullName() : null,
                a.getAdjustedAt(), a.getReason(), a.getChanges());
    }
}
