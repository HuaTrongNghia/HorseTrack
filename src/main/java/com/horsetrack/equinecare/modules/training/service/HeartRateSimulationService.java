package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.common.exception.ConflictException;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.training.dto.SessionReadingRequestDTO;
import com.horsetrack.equinecare.modules.training.dto.SessionRecoveryRequestDTO;
import com.horsetrack.equinecare.modules.training.entity.SessionReading;
import com.horsetrack.equinecare.modules.training.entity.TrainingAlert;
import com.horsetrack.equinecare.modules.training.entity.TrainingPlanAdjustment;
import com.horsetrack.equinecare.modules.training.entity.TrainingSession;
import com.horsetrack.equinecare.modules.training.repository.SessionReadingRepository;
import com.horsetrack.equinecare.modules.training.repository.TrainingAlertRepository;
import com.horsetrack.equinecare.modules.training.repository.TrainingPlanAdjustmentRepository;
import com.horsetrack.equinecare.modules.training.repository.TrainingSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Phiên mô phỏng nhịp tim: FE gửi số đo mỗi 1,8 giây. Vượt ngưỡng 5 lần liên tiếp thì phiên tự tạm dừng chờ HLV
 * và tạo cảnh báo (lần 10, 15… tạo thêm); số đo trong ngưỡng đưa đếm về 0. Hồi phục về [ngưỡng dưới − 5, ngưỡng trên]
 * thì ghi thời gian hồi phục; Groom chỉ tự tập tiếp khi chưa có cảnh báo, còn lại chờ HLV xác nhận và quyết định.
 */
@Service
@RequiredArgsConstructor
public class HeartRateSimulationService {

    private final TrainingSessionRepository sessionRepository;
    private final SessionReadingRepository readingRepository;
    private final TrainingAlertRepository alertRepository;
    private final TrainingPlanAdjustmentRepository adjustmentRepository;
    private final SessionReadingView readingView;
    private final AuditTrail auditTrail;

    @Value("${app.training.simulation-tick-seconds:10}")
    private int tickSeconds = 10;

    public static boolean wantsSimulation(TrainingSession session, Boolean requested) {
        return SimulationRules.isSimulated(session) || Boolean.TRUE.equals(requested);
    }

    public void addReading(TrainingSession session, SessionReadingRequestDTO request, Consumer<String> notifyTrainer) {
        boolean running = TrainingPlanActivator.SESSION_IN_PROGRESS.equalsIgnoreCase(session.getStatus());
        boolean paused = TrainingPlanActivator.SESSION_PAUSED_PENDING_TRAINER.equalsIgnoreCase(session.getStatus());
        if (!running && !paused) {
            throw new IllegalArgumentException("Chỉ nhận số đo khi buổi tập đang diễn ra (hiện tại: " + session.getStatus() + ").");
        }
        if (session.getRecoveryState() != null) {
            throw new ConflictException("Ngựa đang trong giai đoạn hồi phục, gửi số đo vào /recovery.");
        }
        if (session.getTotalDistanceM() == null) {
            throw new IllegalArgumentException("Phiên chưa có quãng đường, hãy bắt đầu buổi tập trước.");
        }
        markSimulated(session);

        HeartRateRange range = readingView.heartRateRange(session);
        BigDecimal maxSpeed = readingView.maxSpeedKmh(session);
        // A paused horse is stationary even if the client keeps sending the previous running speed.
        // BR_F2.2_02: Khi tạm dừng vẫn ghi số đo, tốc độ bằng 0 và không cộng quãng đường.
        BigDecimal speed = running ? request.getSpeedKmh() : BigDecimal.ZERO;
        List<String> codes = new ArrayList<>();
        List<String> over = new ArrayList<>();
        String heartRateCode = range.alertReason(request.getHeartRate());
        if (HeartRateRange.HEART_RATE_LOW.equals(heartRateCode)) {
            codes.add(heartRateCode);
            over.add("Nhịp tim " + request.getHeartRate() + " bpm thấp hơn ngưỡng dưới " + range.min() + " bpm");
        } else if (HeartRateRange.HEART_RATE_HIGH.equals(heartRateCode)) {
            codes.add(heartRateCode);
            over.add("Nhịp tim " + request.getHeartRate() + " bpm vượt ngưỡng " + range.max() + " bpm");
        }
        if (speed.compareTo(maxSpeed) > 0) {
            codes.add("SPEED_HIGH");
            over.add("Tốc độ " + plain(speed) + " km/h vượt ngưỡng " + plain(maxSpeed) + " km/h");
        }
        boolean exceeded = !codes.isEmpty();

        BigDecimal total = session.getTotalDistanceM();
        BigDecimal before = SimulationRules.covered(session);
        int segmentNo = SimulationRules.segmentNoAt(session, before);
        SessionDistanceTracking.Segment segment = SimulationRules.bounds(session, segmentNo, before);
        if (running) session.setDistanceCoveredM(SimulationRules.advance(total, before, speed, tickSeconds));

        LocalDateTime now = LocalDateTime.now().withNano(0);
        readingRepository.save(SessionReading.builder()
                .session(session).readingPhase(SessionReading.PHASE_SESSION).recordedAt(now)
                .heartRateBpm(request.getHeartRate()).speedKmh(speed)
                .segmentNo(segmentNo).segmentStartM(segment.fromM()).segmentEndM(segment.toM())
                .minHeartRate(range.min()).maxHeartRate(range.max())
                .alertReasonCodes(String.join(",", codes)).thresholdExceeded(exceeded).simulated(true).build());

        // BR_F2.2_11: Trong mô phỏng, số đo an toàn đặt lại bộ đếm bất thường liên tiếp.
        int count = exceeded ? count(session) + 1 : 0;
        session.setConsecutiveExceedCount(count);
        // BR_F2.2_02: Mỗi 5 số đo bất thường liên tiếp tạo cảnh báo và tạm dừng phiên đang chạy.
        if (count > 0 && count % SimulationRules.ALERT_EVERY == 0) {
            String reason = String.join(", ", over) + " " + count + " lần liên tiếp (mô phỏng).";
            alertRepository.save(TrainingAlert.builder()
                    .session(session).exceedCount(count).heartRateBpm(request.getHeartRate()).speedKmh(speed)
                    .minHeartRate(range.min()).maxHeartRate(range.max()).alertReason(cut(reason, 500))
                    .status(TrainingAlert.UNSEEN).createdAt(now).build());
            if (running) {
                session.setStatus(TrainingPlanActivator.SESSION_PAUSED_PENDING_TRAINER);
                session.setPausedAt(now);
                session.setPausedReason(cut(reason, 500));
                session.setNotes(append(session.getNotes(), "Tạm dừng lúc " + now.toLocalTime() + ": " + reason));
                auditTrail.record("PAUSE_SESSION", "training_sessions", "status=IN_PROGRESS",
                        "status=PAUSED_PENDING_TRAINER | buổi tập #" + session.getSessionId() + " | " + reason);
            } else {
                auditTrail.record("TRAINING_ALERT", "training_sessions", null,
                        "buổi tập #" + session.getSessionId() + " | cảnh báo lặp lại lần " + count + " | " + reason);
            }
            sessionRepository.save(session);
            notifyTrainer.accept(reason);
            return;
        }
        sessionRepository.save(session);
    }

    public void addRecovery(TrainingSession session, SessionRecoveryRequestDTO request) {
        boolean running = TrainingPlanActivator.SESSION_IN_PROGRESS.equalsIgnoreCase(session.getStatus());
        boolean paused = TrainingPlanActivator.SESSION_PAUSED_PENDING_TRAINER.equalsIgnoreCase(session.getStatus());
        if (!running && !paused) {
            throw new IllegalArgumentException("Chỉ ghi nhịp tim hồi phục khi buổi tập đang diễn ra hoặc tạm dừng (hiện tại: " + session.getStatus() + ").");
        }
        markSimulated(session);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        if (session.getRecoveryState() == null) {
            session.setRecoveryState(SimulationRules.RECOVERING);
            session.setRecoveryStartedAt(now);
            session.setRecoveryDurationSeconds(null);
        }
        session.setConsecutiveExceedCount(0);
        HeartRateRange range = readingView.heartRateRange(session);
        boolean safe = range.alertReason(request.getHeartRate()) == null;
        BigDecimal total = session.getTotalDistanceM();
        BigDecimal covered = SimulationRules.covered(session);
        Integer segmentNo = total == null ? null : SimulationRules.segmentNoAt(session, covered);
        SessionDistanceTracking.Segment segment = total == null ? null : SimulationRules.bounds(session, segmentNo, covered);
        readingRepository.save(SessionReading.builder()
                .session(session).readingPhase(SessionReading.PHASE_RECOVERY).recordedAt(now)
                .heartRateBpm(request.getHeartRate()).speedKmh(BigDecimal.ZERO)
                .segmentNo(segmentNo).segmentStartM(segment == null ? null : segment.fromM()).segmentEndM(segment == null ? null : segment.toM())
                .minHeartRate(range.min()).maxHeartRate(range.max())
                .alertReasonCodes(safe ? "" : range.alertReason(request.getHeartRate()))
                .thresholdExceeded(!safe).simulated(true).build());
        if (!safe && SimulationRules.RECOVERED.equals(session.getRecoveryState())) {
            session.setRecoveryState(SimulationRules.RECOVERING);
            session.setRecoveryStartedAt(now);
            session.setRecoveryDurationSeconds(null);
        } else if (safe && SimulationRules.RECOVERING.equals(session.getRecoveryState())) {
            long seconds = session.getRecoveryStartedAt() == null ? 1 : Duration.between(session.getRecoveryStartedAt(), now).getSeconds();
            session.setRecoveryState(SimulationRules.RECOVERED);
            session.setRecoveryDurationSeconds((int) Math.max(1, seconds));
            auditTrail.record("HORSE_RECOVERED", "training_sessions", "recovery_state=RECOVERING",
                    "recovery_state=RECOVERED | buổi tập #" + session.getSessionId() + " | sau " + session.getRecoveryDurationSeconds() + " giây");
        }
        sessionRepository.save(session);
    }

    public void resumeTraining(TrainingSession session) {
        if (!SimulationRules.isSimulated(session)) {
            throw new IllegalArgumentException("Chỉ phiên mô phỏng mới tự tiếp tục sau hồi phục.");
        }
        if (TrainingPlanActivator.SESSION_PAUSED_PENDING_TRAINER.equalsIgnoreCase(session.getStatus())) {
            throw new ConflictException("Đã báo HLV, chờ HLV quyết định.");
        }
        if (!TrainingPlanActivator.SESSION_IN_PROGRESS.equalsIgnoreCase(session.getStatus())) {
            throw new IllegalArgumentException("Phiên không còn diễn ra (hiện tại: " + session.getStatus() + ").");
        }
        if (!SimulationRules.RECOVERED.equals(session.getRecoveryState())) {
            throw new IllegalArgumentException("Ngựa chưa hồi phục về ngưỡng an toàn.");
        }
        boolean openAlert = alertRepository.findBySession_SessionIdOrderByAlertIdAsc(session.getSessionId()).stream()
                .anyMatch(a -> !TrainingAlert.RESOLVED.equals(a.getStatus()));
        if (openAlert) throw new ConflictException("Đã báo HLV, chờ HLV quyết định.");
        clearRecovery(session);
        sessionRepository.save(session);
        auditTrail.record("RESUME_AFTER_RECOVERY", "training_sessions", "recovery_state=RECOVERED",
                "status=IN_PROGRESS | buổi tập #" + session.getSessionId() + " | Groom cho tập tiếp sau hồi phục");
    }

    public int acknowledge(TrainingSession session, User trainer) {
        // BR_F2.2_12: Ghi người và giờ xác nhận cảnh báo chưa xem, giữ nguyên trạng thái phiên.
        List<TrainingAlert> unseen = alertRepository.findBySession_SessionIdOrderByAlertIdAsc(session.getSessionId()).stream()
                .filter(a -> TrainingAlert.UNSEEN.equals(a.getStatus())).toList();
        if (unseen.isEmpty()) throw new IllegalArgumentException("Không có cảnh báo mới cần xác nhận.");
        LocalDateTime now = LocalDateTime.now().withNano(0);
        unseen.forEach(a -> {
            a.setStatus(TrainingAlert.ACKNOWLEDGED);
            a.setAcknowledgedAt(now);
            a.setAcknowledgedBy(trainer);
        });
        alertRepository.saveAll(unseen);
        auditTrail.record("ACKNOWLEDGE_ALERT", "training_alerts", "status=UNSEEN",
                "status=ACKNOWLEDGED | buổi tập #" + session.getSessionId() + " | " + unseen.size() + " cảnh báo");
        return unseen.size();
    }

    /** HLV dừng hoặc điều chỉnh phiên mô phỏng: phải xác nhận hết cảnh báo trước, sau đó cảnh báo chuyển RESOLVED. */
    public void settleForTrainerDecision(TrainingSession session) {
        if (!SimulationRules.isSimulated(session)) return;
        List<TrainingAlert> alerts = alertRepository.findBySession_SessionIdOrderByAlertIdAsc(session.getSessionId());
        // BR_F2.2_12: HLV phải xác nhận hết cảnh báo chưa xem trước khi quyết định.
        if (alerts.stream().anyMatch(a -> TrainingAlert.UNSEEN.equals(a.getStatus()))) {
            throw new ConflictException("Hãy xác nhận đã nhận cảnh báo trước khi quyết định.");
        }
        LocalDateTime now = LocalDateTime.now().withNano(0);
        List<TrainingAlert> open = alerts.stream().filter(a -> !TrainingAlert.RESOLVED.equals(a.getStatus())).toList();
        open.forEach(a -> {
            a.setStatus(TrainingAlert.RESOLVED);
            a.setResolvedAt(now);
        });
        alertRepository.saveAll(open);
        clearRecovery(session);
    }

    public void recordAdjustment(TrainingSession session, User trainer, String reason, String changes) {
        adjustmentRepository.save(TrainingPlanAdjustment.builder()
                .session(session).plan(session.getTrainingPlan()).adjustedBy(trainer)
                .adjustedAt(LocalDateTime.now().withNano(0)).reason(cut(reason, 500))
                .changes(changes == null ? null : cut(changes, 1000)).build());
    }

    public static void validateTrainerReason(TrainingSession session, String reason) {
        // BR_F2.2_02: Lý do điều chỉnh phiên mô phỏng phải có ít nhất 5 ký tự.
        if (!SimulationRules.isSimulated(session)) return;
        int length = reason == null ? 0 : reason.trim().length();
        if (length < 5 || length > 500) throw new IllegalArgumentException("Lý do từ 5 đến 500 ký tự.");
    }

    public void assertCompletable(TrainingSession session, List<SessionReading> readings) {
        if (TrainingPlanActivator.SESSION_PAUSED_PENDING_TRAINER.equalsIgnoreCase(session.getStatus())
                || SimulationRules.RECOVERING.equals(session.getRecoveryState())) {
            throw new ConflictException("Phiên đang chờ HLV hoặc đang hồi phục, chưa kết thúc được.");
        }
        boolean hasReading = readings != null && readings.stream().anyMatch(r -> SessionReading.PHASE_SESSION.equals(r.getReadingPhase()));
        if (!hasReading) throw new IllegalArgumentException("Chưa có số đo nào, chưa kết thúc được phiên.");
        session.setRecoveryState(null);
        session.setRecoveryStartedAt(null);
    }

    private static void markSimulated(TrainingSession session) {
        if (SimulationRules.isSimulated(session)) return;
        session.setSimulated(true);
        session.setConsecutiveExceedCount(0);
        session.setDistanceCoveredM(BigDecimal.ZERO.setScale(2));
    }

    private static void clearRecovery(TrainingSession session) {
        session.setRecoveryState(null);
        session.setRecoveryStartedAt(null);
        session.setConsecutiveExceedCount(0);
    }

    private static int count(TrainingSession session) {
        return session.getConsecutiveExceedCount() == null ? 0 : session.getConsecutiveExceedCount();
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private static String cut(String v, int max) {
        return v.length() > max ? v.substring(0, max) : v;
    }

    private static String append(String notes, String add) {
        String v = notes == null || notes.isBlank() ? add : notes + " | " + add;
        return v.length() > 4000 ? v.substring(0, 4000) : v;
    }
}
