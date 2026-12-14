package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.common.exception.ResourceNotFoundException;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.service.HorseAccessGuard;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.notification.service.EmailService;
import com.horsetrack.equinecare.modules.training.dto.*;
import com.horsetrack.equinecare.modules.training.entity.SessionReading;
import com.horsetrack.equinecare.modules.training.entity.TrainingPlan;
import com.horsetrack.equinecare.modules.training.entity.TrainingSession;
import com.horsetrack.equinecare.modules.training.repository.SessionReadingRepository;
import com.horsetrack.equinecare.modules.training.repository.TrainingSessionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * F22-02: Groom bắt đầu buổi tập và nhập chỉ số; chỉ số vượt ngưỡng thì buổi tập tự tạm dừng
 * (PAUSED_PENDING_TRAINER), chặn nhập tiếp và báo HLV. Khi tạm dừng Groom nhập nhịp tim hồi phục;
 * HLV điều chỉnh và quyết định tập tiếp ngay, hoặc dừng & gửi bác sĩ (PUT /stop).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionMonitorService {

    private final TrainingSessionRepository sessionRepository;
    private final SessionReadingRepository readingRepository;
    private final UserRepository userRepository;
    private final HorseAccessGuard horseAccessGuard;
    private final TrainingPlanActivator planActivator;
    private final SessionReadingView readingView;
    private final EmailService emailService;
    private final AppNotificationService appNotifications;
    private final AuditTrail auditTrail;
    private final SessionVetLink sessionVetLink;
    private final com.horsetrack.equinecare.modules.tournament.service.RaceTrainingGuard raceTrainingGuard;
    private final com.horsetrack.equinecare.modules.medical.repository.VetCaseRepository vetCaseRepository;
    private final HeartRateSimulationService simulation;
    private final SimulationView simulationView;

    @Transactional
    public TrainingSessionDTO start(Integer sessionId) {
        User groom = currentUser();
        TrainingSession session = findSession(sessionId);
        checkAssignedGroom(session, groom);
        if (!TrainingPlanActivator.SESSION_CONFIRMED.equalsIgnoreCase(session.getStatus())) {
            throw new IllegalArgumentException("Chỉ bắt đầu được buổi tập đã xác nhận (hiện tại: " + session.getStatus() + ").");
        }
        LocalDateTime now = LocalDateTime.now();
        SessionStartWindow.assertCanStart(session.getSessionDate(), now);
        checkNotLocked(session, "bắt đầu buổi tập");
        checkNoPendingSessionStopCase(session);
        TrainingPlan plan = session.getTrainingPlan();
        planActivator.tryActivate(plan, now.toLocalDate());
        if (plan != null && !TrainingPlanActivator.PLAN_ACTIVE.equalsIgnoreCase(plan.getStatus())) {
            throw new IllegalArgumentException("Giáo án '" + plan.getPlanName() + "' đang ở trạng thái " + plan.getStatus() + ", chưa thể bắt đầu buổi tập.");
        }
        SessionDistanceTracking.initialize(session);
        session.setStatus(TrainingPlanActivator.SESSION_IN_PROGRESS);
        session.setStartedAt(now.withNano(0));
        sessionRepository.save(session);
        auditTrail.record("START_SESSION", "training_sessions", "status=CONFIRMED",
                "status=IN_PROGRESS | buổi tập #" + session.getSessionId() + horseLabel(session));
        return toDto(session);
    }

    @Transactional
    public TrainingSessionDTO addReading(Integer sessionId, SessionReadingRequestDTO request) {
        User groom = currentUser();
        TrainingSession session = findSession(sessionId);
        checkAssignedGroom(session, groom);
        if (HeartRateSimulationService.wantsSimulation(session, request.getSimulated())) {
            checkNotLocked(session, "nhập chỉ số");
            simulation.addReading(session, request, reason -> notifyTrainer(session, reason));
            return toDto(session);
        }
        if (TrainingPlanActivator.SESSION_PAUSED_PENDING_TRAINER.equalsIgnoreCase(session.getStatus())) {
            throw new IllegalArgumentException("Buổi tập đang tạm dừng chờ HLV quyết định, không nhập thêm chỉ số đoạn đường.");
        }
        if (!TrainingPlanActivator.SESSION_IN_PROGRESS.equalsIgnoreCase(session.getStatus())) {
            throw new IllegalArgumentException("Chỉ nhập chỉ số khi buổi tập đang diễn ra (hiện tại: " + session.getStatus() + "). Hãy bắt đầu buổi tập trước.");
        }
        checkNotLocked(session, "nhập chỉ số");

        boolean tracked = session.getTotalDistanceM() != null;
        List<SessionReading> previous = readingRepository.findBySession_SessionIdInOrderByRecordedAtAscReadingIdAsc(List.of(sessionId));
        SessionDistanceTracking.Segment segment = tracked ? SessionDistanceTracking.next(session, previous, request.getSegmentNo()) : null;
        if (!tracked && request.getSegmentNo() != null) {
            throw new IllegalArgumentException("Phiên cũ nhập theo giờ, không chuyển các lần đo cũ thành đoạn đường.");
        }
        LocalDateTime at = tracked ? LocalDateTime.now().withNano(0) : parseTime(request.getTime(), session);
        HeartRateRange heartRateRange = readingView.heartRateRange(session);
        BigDecimal maxSpeed = readingView.maxSpeedKmh(session);
        List<String> over = new ArrayList<>();
        List<String> codes = new ArrayList<>();
        String heartRateCode = heartRateRange.alertReason(request.getHeartRate());
        if (HeartRateRange.HEART_RATE_LOW.equals(heartRateCode)) {
            over.add("nhịp tim " + request.getHeartRate() + " bpm thấp hơn ngưỡng cảnh báo "
                    + (heartRateRange.min() - 5) + " bpm");
            codes.add(heartRateCode);
        } else if (HeartRateRange.HEART_RATE_HIGH.equals(heartRateCode)) {
            over.add("nhịp tim " + request.getHeartRate() + " bpm vượt ngưỡng " + heartRateRange.max() + " bpm");
            codes.add(heartRateCode);
        }
        if (request.getSpeedKmh().compareTo(maxSpeed) > 0) {
            over.add("tốc độ " + plain(request.getSpeedKmh()) + " km/h vượt ngưỡng " + plain(maxSpeed) + " km/h");
            codes.add("SPEED_HIGH");
        }
        readingRepository.save(SessionReading.builder()
                .session(session).readingPhase(SessionReading.PHASE_SESSION).recordedAt(at)
                .heartRateBpm(request.getHeartRate()).speedKmh(request.getSpeedKmh())
                .segmentNo(segment == null ? null : segment.segmentNo())
                .segmentStartM(segment == null ? null : segment.fromM())
                .segmentEndM(segment == null ? null : segment.toM())
                .minHeartRate(heartRateRange.min()).maxHeartRate(heartRateRange.max())
                .alertReasonCodes(String.join(",", codes))
                .thresholdExceeded(!over.isEmpty()).build());
        if (!over.isEmpty()) {
            String reason = String.join(", ", over);
            reason = Character.toUpperCase(reason.charAt(0)) + reason.substring(1);
            session.setStatus(TrainingPlanActivator.SESSION_PAUSED_PENDING_TRAINER);
            session.setPausedAt(at);
            session.setPausedReason(reason.length() > 500 ? reason.substring(0, 500) : reason);
            session.setNotes(append(session.getNotes(), "Tạm dừng lúc " + at.toLocalTime().withNano(0) + ": " + reason));
            sessionRepository.save(session);
            auditTrail.record("PAUSE_SESSION", "training_sessions", "status=IN_PROGRESS",
                    "status=PAUSED_PENDING_TRAINER | buổi tập #" + session.getSessionId() + horseLabel(session) + " | " + reason);
            notifyTrainer(session, reason);
        }
        return toDto(session);
    }

    @Transactional
    public TrainingSessionDTO addRecovery(Integer sessionId, SessionRecoveryRequestDTO request) {
        User groom = currentUser();
        TrainingSession session = findSession(sessionId);
        checkAssignedGroom(session, groom);
        if (HeartRateSimulationService.wantsSimulation(session, request.getSimulated())) {
            simulation.addRecovery(session, request);
            return toDto(session);
        }
        if (!TrainingPlanActivator.SESSION_PAUSED_PENDING_TRAINER.equalsIgnoreCase(session.getStatus())) {
            throw new IllegalArgumentException("Chỉ nhập nhịp tim hồi phục khi buổi tập đang tạm dừng chờ HLV (hiện tại: " + session.getStatus() + ").");
        }
        HeartRateRange heartRateRange = readingView.heartRateRange(session);
        String heartRateCode = heartRateRange.alertReason(request.getHeartRate());
        readingRepository.save(SessionReading.builder()
                .session(session)
                .readingPhase(SessionReading.PHASE_RECOVERY)
                .recordedAt(session.getTotalDistanceM() == null ? parseTime(request.getTime(), session) : LocalDateTime.now().withNano(0))
                .heartRateBpm(request.getHeartRate())
                .speedKmh(BigDecimal.ZERO)
                .minHeartRate(heartRateRange.min()).maxHeartRate(heartRateRange.max())
                .alertReasonCodes(heartRateCode != null ? heartRateCode : "")
                .thresholdExceeded(heartRateCode != null)
                .build());
        return toDto(session);
    }

    @Transactional
    public TrainingSessionDTO resume(Integer sessionId, SessionResumeRequestDTO request) {
        User user = currentUser();
        TrainingSession session = findSession(sessionId);
        Horse horse = session.getTrainingPlan() != null ? session.getTrainingPlan().getHorse() : null;
        if (!"Trainer".equalsIgnoreCase(user.getRoleName())) {
            throw new AccessDeniedException("Chỉ HLV phụ trách ngựa mới được cho buổi tập tiếp tục");
        }
        horseAccessGuard.checkAssigned(horse);
        SessionStopState.assertTrainerCanDecide(session);
        if (!TrainingPlanActivator.SESSION_PAUSED_PENDING_TRAINER.equalsIgnoreCase(session.getStatus())) {
            throw new IllegalArgumentException("Chỉ cho tập tiếp buổi tập đang tạm dừng chờ HLV (hiện tại: " + session.getStatus() + ").");
        }
        checkNotLocked(session, "tiếp tục buổi tập");

        // So với ngưỡng đang áp dụng lúc tạm dừng (không dùng ngưỡng mới để tránh nới ngưỡng cho qua)
        HeartRateRange oldRange = readingView.heartRateRange(session);
        int max = request.getMaxHeartRate() != null ? request.getMaxHeartRate() : oldRange.max();
        if (max > oldRange.max()) {
            throw new IllegalArgumentException("Ngưỡng nhịp tim mới không được cao hơn ngưỡng lúc tạm dừng (" + oldRange.max() + " bpm).");
        }
        Integer min = request.getMinHeartRate() != null ? request.getMinHeartRate() : session.getMinHeartRate();
        HeartRateRange range = HeartRateRange.resolve(min, max);
        if (!StringUtils.hasText(request.getNote())) {
            throw new IllegalArgumentException("Phải ghi nội dung điều chỉnh.");
        }
        HeartRateSimulationService.validateTrainerReason(session, request.getNote());
        if (SimulationRules.isSimulated(session)) simulation.settleForTrainerDecision(session);
        // Nâng giai đoạn lên cường độ Cao: không được nếu giai đoạn rơi vào 7 ngày trước giải mà ngựa đã được HLV xác nhận thi
        String newIntensity = TrainingPlanPhases.intensityOf(request.getIntensity());
        TrainingPlan plan = session.getTrainingPlan();
        if (newIntensity != null && plan != null && session.getSessionDate() != null) {
            TrainingPlanPhases.phaseOn(plan, session.getSessionDate().toLocalDate()).ifPresent(ph -> {
                LocalDate[] dates = TrainingPlanPhases.rangeOf(plan, ph);
                raceTrainingGuard.assertAllowed(horse, dates[0], dates[1], newIntensity, "điều chỉnh giai đoạn " + ph.getPhaseNo() + " lên");
            });
        }
        if (request.getDistanceM() != null && session.getTotalDistanceM() != null) {
            var savedReadings = readingRepository.findBySession_SessionIdInOrderByRecordedAtAscReadingIdAsc(List.of(sessionId));
            SessionDistanceTracking.adjustDistance(session, savedReadings, BigDecimal.valueOf(request.getDistanceM()));
        }
        // BR_F2.2_02: Áp dụng điều chỉnh của HLV để tiếp tục phiên đang tạm dừng.
        applyPhaseAdjustment(session, request);
        if (request.getTargetSpeedKmh() != null) session.setTargetSpeedKmh(request.getTargetSpeedKmh());

        List<String> parts = new ArrayList<>();
        if (StringUtils.hasText(request.getIntensity())) parts.add("cường độ " + request.getIntensity().trim());
        if (request.getDistanceM() != null) parts.add("cự ly " + request.getDistanceM() + " m");
        if (request.getTargetSpeedKmh() != null) parts.add("tốc độ mục tiêu " + plain(request.getTargetSpeedKmh()) + " km/h");
        if (request.getMinHeartRate() != null || request.getMaxHeartRate() != null) {
            parts.add("ngưỡng nhịp tim " + oldRange.min() + "–" + oldRange.max()
                    + " -> " + range.min() + "–" + range.max() + " bpm");
            if (request.getMinHeartRate() != null) session.setMinHeartRate(range.min());
            if (request.getMaxHeartRate() != null) session.setMaxHeartRate(range.max());
        }
        StringBuilder adjust = new StringBuilder("HLV " + user.getFullName() + " cho tập tiếp");
        if (!parts.isEmpty()) adjust.append(" (").append(String.join(", ", parts)).append(")");
        if (StringUtils.hasText(request.getNote())) adjust.append(": ").append(request.getNote().trim());

        if (SimulationRules.isSimulated(session)) {
            simulation.recordAdjustment(session, user, request.getNote().trim(), parts.isEmpty() ? null : String.join(", ", parts));
        }
        String pausedReason = session.getPausedReason();
        session.setStatus(TrainingPlanActivator.SESSION_IN_PROGRESS);
        session.setPausedAt(null);
        session.setPausedReason(null);
        session.setNotes(append(session.getNotes(), adjust.toString()));
        sessionRepository.save(session);
        auditTrail.record("RESUME_SESSION", "training_sessions", "status=PAUSED_PENDING_TRAINER | " + pausedReason,
                "status=IN_PROGRESS | buổi tập #" + session.getSessionId() + horseLabel(session) + " | HLV điều chỉnh và quyết định tập tiếp");
        if (session.getAssignedTo() != null) {
            appNotifications.push(session.getAssignedTo(), "TRAINING_RESUMED", "HLV đã cho phiên tập tiếp tục",
                    adjust.toString(), "/groom/sessions");
        }
        return toDto(session);
    }

    @Transactional
    public TrainingSessionDTO resumeTraining(Integer sessionId) {
        User groom = currentUser();
        TrainingSession session = findSession(sessionId);
        checkAssignedGroom(session, groom);
        checkNotLocked(session, "tiếp tục buổi tập");
        simulation.resumeTraining(session);
        return toDto(session);
    }

    @Transactional
    public TrainingSessionDTO acknowledgeAlert(Integer sessionId) {
        User user = currentUser();
        TrainingSession session = findSession(sessionId);
        if (!"Trainer".equalsIgnoreCase(user.getRoleName())) {
            throw new AccessDeniedException("Chỉ HLV phụ trách ngựa mới được xác nhận cảnh báo");
        }
        horseAccessGuard.checkAssigned(session.getTrainingPlan() != null ? session.getTrainingPlan().getHorse() : null);
        SessionStopState.assertTrainerCanDecide(session);
        simulation.acknowledge(session, user);
        return toDto(session);
    }

    public TrainingSessionDTO toDto(TrainingSession s) {
        List<SessionReading> list = readingView.load(List.of(s)).get(s.getSessionId());
        HeartRateRange heartRateRange = readingView.heartRateRange(s);
        TrainingSessionDTO dto = TrainingSessionDTO.builder()
                .sessionId(s.getSessionId())
                .sessionDate(s.getSessionDate())
                .activityType(s.getActivityType())
                .status(s.getStatus())
                .notes(SessionEvaluationHelper.removeEvaluation(s.getNotes()))
                .assignedToId(s.getAssignedTo() != null ? s.getAssignedTo().getUserId() : null)
                .assignedToName(s.getAssignedTo() != null ? s.getAssignedTo().getFullName() : null)
                .minHeartRate(heartRateRange.min())
                .maxHeartRate(heartRateRange.max())
                .maxSpeedKmh(readingView.maxSpeedKmh(s))
                .totalDistanceM(s.getTotalDistanceM())
                .targetSpeedKmh(s.getTargetSpeedKmh())
                .segments(SessionDistanceTracking.segments(s, list))
                .monitoringStatus(readingView.monitoringStatus(s, list))
                .startedAt(s.getStartedAt())
                .pausedAt(s.getPausedAt())
                .pausedReason(s.getPausedReason())
                .readings(readingView.phase(list, SessionReading.PHASE_SESSION))
                .recovery(readingView.phase(list, SessionReading.PHASE_RECOVERY))
                .canGroomStop(false).stoppedBy(s.getStoppedBy()).stopCaseCode(s.getStopCaseCode())
                .vetCaseCode(sessionVetLink.caseCodes(List.of(s.getSessionId())).get(s.getSessionId()))
                .build();
        if (SimulationRules.isSimulated(s)) simulationView.load(List.of(s)).fill(dto, s, list);
        return dto;
    }

    private void applyPhaseAdjustment(TrainingSession session, SessionResumeRequestDTO request) {
        TrainingPlan plan = session.getTrainingPlan();
        if (plan == null || session.getSessionDate() == null) {
            return;
        }
        TrainingPlanPhases.phaseOn(plan, session.getSessionDate().toLocalDate()).ifPresent(ph -> {
            String intensity = TrainingPlanPhases.intensityOf(request.getIntensity());
            if (intensity != null) {
                ph.setIntensity(intensity);
            }
            if (request.getDistanceM() != null) {
                ph.setDistanceM(BigDecimal.valueOf(request.getDistanceM()));
            }
            boolean adjustHeartRate = request.getMinHeartRate() != null || request.getMaxHeartRate() != null;
            if (adjustHeartRate) {
                Integer min = request.getMinHeartRate() != null ? request.getMinHeartRate() : ph.getMinHeartRate();
                Integer max = request.getMaxHeartRate() != null ? request.getMaxHeartRate() : ph.getHrLimitBpm();
                HeartRateRange.resolve(min, max != null ? max : readingView.defaultMaxHeartRate());
                ph.setMinHeartRate(min);
                ph.setHrLimitBpm(max);
            }
            if (request.getTargetSpeedKmh() != null) ph.setTargetSpeedKmh(request.getTargetSpeedKmh());
            for (TrainingSession next : plan.getSessions()) {
                if (next.getSessionDate() == null || next.getStartedAt() != null
                        || next.getSessionDate().isBefore(session.getSessionDate())
                        || !("PENDING".equalsIgnoreCase(next.getStatus()) || "CONFIRMED".equalsIgnoreCase(next.getStatus()))) continue;
                if (TrainingPlanPhases.phaseOn(plan, next.getSessionDate().toLocalDate()).orElse(null) != ph) continue;
                if (adjustHeartRate) {
                    Integer min = request.getMinHeartRate() != null ? request.getMinHeartRate() : next.getMinHeartRate();
                    int max = request.getMaxHeartRate() != null ? request.getMaxHeartRate() : readingView.maxHeartRate(next);
                    HeartRateRange.resolve(min, max);
                    if (request.getMinHeartRate() != null) next.setMinHeartRate(min);
                    if (request.getMaxHeartRate() != null) next.setMaxHeartRate(max);
                }
                if (request.getDistanceM() != null || request.getTargetSpeedKmh() != null) SessionDistanceTracking.initialize(next);
            }
        });
    }

    // "HH:mm" / "HH:mm:ss" theo ngày của buổi tập, hoặc ISO date-time; bỏ trống = bây giờ
    private static LocalDateTime parseTime(String time, TrainingSession session) {
        if (!StringUtils.hasText(time)) {
            return LocalDateTime.now().withNano(0);
        }
        String t = time.trim();
        try {
            if (t.contains("T")) {
                return LocalDateTime.parse(t.length() > 19 ? t.substring(0, 19) : t);
            }
            LocalDate day = session.getSessionDate() != null ? session.getSessionDate().toLocalDate() : LocalDate.now();
            return day.atTime(LocalTime.parse(t.length() == 5 ? t + ":00" : t));
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Giờ đo '" + time + "' không hợp lệ (dạng HH:mm hoặc yyyy-MM-ddTHH:mm).");
        }
    }

    private void notifyTrainer(TrainingSession session, String reason) {
        TrainingPlan plan = session.getTrainingPlan();
        Horse horse = plan != null ? plan.getHorse() : null;
        User trainer = horse != null && horse.getAssignedTrainer() != null ? horse.getAssignedTrainer()
                : plan != null ? plan.getHeadTrainer() : null;
        if (trainer == null) {
            log.warn("Buổi tập #{} tạm dừng nhưng không có HLV để báo", session.getSessionId());
            return;
        }
        String horseName = horse != null ? horse.getHorseName() : "?";
        String title = "Buổi tập của ngựa " + horseName + " tạm dừng do vượt ngưỡng";
        String plain = "Buổi tập #" + session.getSessionId() + " (" + session.getActivityType() + ") của ngựa "
                + horseName + " đã tự tạm dừng: " + reason + ". Vào phiên tập để cho tiếp hoặc dừng gửi bác sĩ.";
        appNotifications.push(trainer, "TRAINING_PAUSE", title, plain, "/trainer");
        if (!StringUtils.hasText(trainer.getEmail())) return;
        try {
            emailService.sendAsync("TRAINING_PAUSE", trainer.getEmail(), "[HorseTrack] " + title,
                    "<p>Xin chào <b>" + HtmlUtils.htmlEscape(String.valueOf(trainer.getFullName())) + "</b>,</p>"
                            + "<p>Buổi tập #" + session.getSessionId() + " (" + HtmlUtils.htmlEscape(session.getActivityType()) + ") của ngựa <b>"
                            + HtmlUtils.htmlEscape(horseName) + "</b> đã tự tạm dừng: " + HtmlUtils.htmlEscape(reason) + ".</p>"
                            + "<p>Hãy vào trang phiên tập để điều chỉnh giáo án và quyết định cho tập tiếp ngay "
                            + "hoặc dừng buổi tập &amp; gửi bác sĩ.</p>");
        } catch (Exception ex) {
            log.warn("Không gửi được email tạm dừng buổi tập tới HLV: {}", ex.getMessage());
        }
    }

    private static void checkAssignedGroom(TrainingSession session, User user) {
        // BR_GEN_06: Chỉ nhân viên được giao phiên mới được thao tác với tư cách người chăm ngựa.
        if (session.getAssignedTo() == null || !session.getAssignedTo().getUserId().equals(user.getUserId())) {
            throw new AccessDeniedException("Bạn không được phân công buổi tập này");
        }
    }

    // Buổi tập trước bị dừng và gửi bác sĩ: chờ bác sĩ đóng ca (hoặc khóa huấn luyện) rồi mới tập tiếp
    private void checkNoPendingSessionStopCase(TrainingSession session) {
        Horse horse = session.getTrainingPlan() != null ? session.getTrainingPlan().getHorse() : null;
        if (horse == null) {
            return;
        }
        // BR_F2.2_07: Chặn bắt đầu buổi mới khi ca khám từ lần dừng tập còn mở.
        vetCaseRepository.findOpenSessionStops(horse.getHorseId()).stream().findFirst()
                .ifPresent(c -> {
                    throw new IllegalArgumentException("Ngựa " + horse.getHorseName() + " đang chờ bác sĩ khám (ca "
                            + (c.getCaseCode() != null ? c.getCaseCode() : "#" + c.getCaseId()) + ") sau buổi tập bị dừng, chưa thể bắt đầu buổi tập mới.");
                });
    }

    private static void checkNotLocked(TrainingSession session, String action) {
        // BR_F2.2_01: Không cho bắt đầu hoặc tiếp tục buổi tập khi ngựa bị khóa y tế.
        Horse horse = session.getTrainingPlan() != null ? session.getTrainingPlan().getHorse() : null;
        if (horse != null && Boolean.TRUE.equals(horse.getIsLocked())) {
            throw new IllegalArgumentException("Ngựa " + horse.getHorseName() + " đang bị khóa huấn luyện (VetLock), không thể " + action + ".");
        }
    }

    private static String horseLabel(TrainingSession s) {
        return s.getTrainingPlan() != null && s.getTrainingPlan().getHorse() != null ? " | ngựa " + s.getTrainingPlan().getHorse().getHorseName() : "";
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private static String append(String notes, String add) {
        String v = StringUtils.hasText(notes) ? notes + " | " + add : add;
        return v.length() > 4000 ? v.substring(0, 4000) : v;
    }

    private TrainingSession findSession(Integer sessionId) {
        return sessionRepository.findByIdForUpdate(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy buổi tập với ID: " + sessionId));
    }

    private User currentUser() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy người dùng: " + username));
    }
}
