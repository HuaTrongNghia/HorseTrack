package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.common.exception.ConflictException;
import com.horsetrack.equinecare.common.exception.ResourceNotFoundException;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.medical.entity.VetCase;
import com.horsetrack.equinecare.modules.medical.repository.VetCaseRepository;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.training.dto.GroomSessionStopRequestDTO;
import com.horsetrack.equinecare.modules.training.dto.SessionStopResultDTO;
import com.horsetrack.equinecare.modules.training.entity.TrainingAlert;
import com.horsetrack.equinecare.modules.training.repository.TrainingAlertRepository;
import com.horsetrack.equinecare.modules.training.repository.TrainingSessionRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GroomSessionStopService {
    private final TrainingSessionRepository sessions;
    private final TrainingAlertRepository alerts;
    private final UserRepository users;
    private final VetCaseRepository cases;
    private final EntityManager entityManager;
    private final SimulationView simulationView;
    private final AppNotificationService notifications;
    private final AuditTrail audit;
    private final TrainingPlanLifecycle lifecycle;

    @Transactional
    public SessionStopResultDTO stop(Integer sessionId, GroomSessionStopRequestDTO request) {
        var user = users.findByUsername(SecurityContextHolder.getContext().getAuthentication().getName())
                .orElseThrow(() -> new AccessDeniedException("Không tìm thấy người dùng."));
        var session = sessions.findByIdForUpdate(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiên tập #" + sessionId));
        // BR_F2.2_08: Chỉ nhân viên được giao mới được dừng khi HLV quá hạn và còn cảnh báo chưa xác nhận.
        if (!"Groom".equals(user.getRoleName()) || session.getAssignedTo() == null
                || !user.getUserId().equals(session.getAssignedTo().getUserId())) {
            throw new AccessDeniedException("Chỉ Mã phu được giao phiên mới được dừng phiên tập.");
        }
        if (!TrainingPlanActivator.SESSION_PAUSED_PENDING_TRAINER.equals(session.getStatus())) {
            throw new ConflictException("Chỉ dừng được phiên đang tạm dừng chờ HLV.");
        }
        var openAlerts = alerts.findBySession_SessionIdOrderByAlertIdAsc(sessionId);
        if (openAlerts.stream().noneMatch(a -> TrainingAlert.UNSEEN.equals(a.getStatus()))) {
            throw new ConflictException("HLV đã nhận cảnh báo, chờ HLV quyết định");
        }
        if (!simulationView.isTrainerOverdue(session, openAlerts)) {
            throw new ConflictException("Chưa quá thời hạn " + simulationView.responseMinutes() + " phút chờ HLV phản hồi.");
        }
        var plan = session.getTrainingPlan();
        var horse = plan.getHorse();
        if (Boolean.TRUE.equals(horse.getIsLocked())) {
            throw new ConflictException("Ngựa đang bị khóa huấn luyện y tế.");
        }
        String description = request.description() == null ? "" : request.description().trim();
        if (description.length() < 5 || description.length() > 1000
                || !List.of("LOW", "MEDIUM", "HIGH", "CRITICAL").contains(String.valueOf(request.severity()))) {
            throw new IllegalArgumentException("Mô tả từ 5 đến 1000 ký tự và mức độ LOW, MEDIUM, HIGH hoặc CRITICAL.");
        }
        String caseDescription = simulationView.overdueDescription(session, description);
        LocalDateTime now = LocalDateTime.now();
        var vetCase = cases.saveAndFlush(VetCase.builder().horse(horse).reportedBy(user)
                .caseType("Vượt ngưỡng khi tập").source("GROOM_REPORT").trainingDayId(sessionId)
                .severity(request.severity()).description(caseDescription).status("NEW").reportedAt(now).build());
        entityManager.refresh(vetCase);
        String code = vetCase.getCaseCode() != null ? vetCase.getCaseCode() : "#" + vetCase.getCaseId();
        // BR_F2.2_08: Ghi nhận nhân viên dừng phiên, liên kết ca thú y và giải quyết các cảnh báo còn mở.
        session.setStatus(TrainingPlanActivator.SESSION_STOPPED);
        session.setStoppedBy("GROOM");
        session.setStopCaseCode(code);
        String note = "Mã phu dừng do HLV không phản hồi sau " + simulationView.responseMinutes()
                + " phút | Ca khám " + code;
        session.setNotes(session.getNotes() == null || session.getNotes().isBlank() ? note : session.getNotes() + " | " + note);
        session.setRecoveryState(null);
        session.setRecoveryStartedAt(null);
        session.setConsecutiveExceedCount(0);
        var unresolved = openAlerts.stream().filter(a -> !TrainingAlert.RESOLVED.equals(a.getStatus())).toList();
        unresolved.forEach(a -> { a.setStatus(TrainingAlert.RESOLVED); a.setResolvedAt(now); });
        alerts.saveAll(unresolved);
        sessions.save(session);
        lifecycle.completeIfFinished(plan);
        String title = "Mã phu đã dừng phiên tập #" + sessionId + " – ca " + code;
        String message = horse.getHorseName() + ": " + caseDescription + ". Ca bác sĩ " + code + ".";
        notifications.pushAll(users.findByRoleNameInAndIsActiveTrue(List.of("Veterinarian")),
                "TRAINING_STOPPED_BY_GROOM", title, message, "/vet/cases");
        var trainer = horse.getAssignedTrainer() != null ? horse.getAssignedTrainer() : plan.getHeadTrainer();
        if (trainer != null) notifications.push(trainer, "TRAINING_STOPPED_BY_GROOM", title, message,
                "/trainer/sessions/" + sessionId);
        notifications.pushAll(users.findByRoleNameInAndIsActiveTrue(List.of("Club Manager")),
                "TRAINING_STOPPED_BY_GROOM", title, message, "/manager/training");
        audit.record("GROOM_STOP_SESSION", "training_sessions", "status=PAUSED_PENDING_TRAINER",
                "status=STOPPED | buổi tập #" + sessionId + " | ca " + code);
        return SessionStopResultDTO.builder().status(session.getStatus()).caseCode(code).build();
    }
}
