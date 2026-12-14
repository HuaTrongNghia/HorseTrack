package com.horsetrack.equinecare.modules.medical.service;

import com.horsetrack.equinecare.common.exception.ResourceNotFoundException;
import com.horsetrack.equinecare.modules.auth.entity.GroomProfile;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.GroomProfileRepository;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.medical.dto.CaseReportRequestDTO;
import com.horsetrack.equinecare.modules.medical.dto.MedicalCaseDTO;
import com.horsetrack.equinecare.modules.medical.dto.VetActionRequestDTO;
import com.horsetrack.equinecare.modules.medical.dto.VetLockRequestDTO;
import com.horsetrack.equinecare.modules.medical.entity.VetCase;
import com.horsetrack.equinecare.modules.medical.entity.TreatmentProtocol;
import com.horsetrack.equinecare.modules.medical.repository.TreatmentProtocolRepository;
import com.horsetrack.equinecare.modules.medical.repository.VetCaseRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MedicalService {

    private final HorseRepository horseRepository;
    private final MedicalRecoveryService medicalRecoveryService;
    private static final Set<String> PROTOCOL_FINISHED = Set.of("COMPLETED", "CANCELLED", "SUPERSEDED");

    private final VetCaseRepository vetCaseRepository;
    private final TreatmentProtocolRepository protocolRepository;
    private final UserRepository userRepository;
    private final GroomProfileRepository groomProfileRepository;
    private final EntityManager entityManager;
    private final com.horsetrack.equinecare.modules.training.service.TrainingLockHandler trainingLockHandler;
    private final com.horsetrack.equinecare.modules.audit.service.AuditTrail auditTrail;
    private final com.horsetrack.equinecare.modules.horse.service.HorseAccessGuard horseAccessGuard;
    private final com.horsetrack.equinecare.modules.training.service.SessionIncidentHandler incidentHandler;
    private final HorseConditionNotifier conditionNotifier;
    private final VetCaseAlert vetCaseAlert;
    private final com.horsetrack.equinecare.modules.training.repository.TrainingSessionRepository sessionRepository;
    private final com.horsetrack.equinecare.modules.notification.service.AppNotificationService appNotifications;
    private final com.horsetrack.equinecare.modules.training.service.SimulationView simulationView;

    @Transactional(readOnly = true)
    public com.horsetrack.equinecare.modules.medical.dto.IncidentRoutingDTO getIncidentRouting(Integer horseId) {
        User reporter = currentUser();
        Horse horse = horseRepository.findById(horseId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ngựa với ID: " + horseId));
        checkReportAccess(horse, reporter);
        var session = "Groom".equals(reporter.getRoleName()) ? currentSession(horseId) : null;
        if (session != null && trainerOverdue(session)) {
            var alert = simulationView.latestOpenAlert(session).orElse(null);
            return new com.horsetrack.equinecare.modules.medical.dto.IncidentRoutingDTO(horseId, "Veterinarian", session.getSessionId(),
                    OVERDUE_LABEL, alert == null ? null : alert.getHeartRateBpm(), alert == null ? null : alert.getSpeedKmh(),
                    alert == null ? null : alert.getMinHeartRate(), alert == null ? null : alert.getMaxHeartRate());
        }
        return new com.horsetrack.equinecare.modules.medical.dto.IncidentRoutingDTO(horseId,
                session == null ? "Veterinarian" : "Trainer", session == null ? null : session.getSessionId(),
                session == null ? "Gửi cho bác sĩ thú y" : "Gửi cho HLV trưởng");
    }

    private static final String OVERDUE_LABEL = "HLV chưa phản hồi, gửi cho bác sĩ thú y";

    // Phiên mô phỏng tự tạm dừng quá hạn mà HLV chưa quyết định: sự cố gửi thẳng bác sĩ, không qua HLV hay Quản lý CLB
    private boolean trainerOverdue(com.horsetrack.equinecare.modules.training.entity.TrainingSession session) {
        return simulationView != null && simulationView.isTrainerOverdue(session);
    }

    private com.horsetrack.equinecare.modules.training.entity.TrainingSession currentSession(Integer horseId) {
        return sessionRepository.findByTrainingPlan_Horse_HorseIdAndStatusInOrderBySessionIdDesc(horseId,
                List.of("IN_PROGRESS", "PAUSED_PENDING_TRAINER")).stream().findFirst().orElse(null);
    }

    private void checkReportAccess(Horse horse, User reporter) {
        horseAccessGuard.checkAssigned(horse);
        // BR_F3_01: Nhân viên chỉ được báo sự cố cho ngựa trong khu phụ trách.
        if ("Groom".equals(reporter.getRoleName())) {
            String horseZone = horse.getStall() != null ? horse.getStall().getBarnZone() : null;
            String groomZone = groomProfileRepository.findById(reporter.getUserId()).map(GroomProfile::getAssignedBarnZone).orElse(null);
            if (horseZone == null || groomZone == null || !horseZone.trim().equalsIgnoreCase(groomZone.trim())) {
                throw new AccessDeniedException("Bạn chỉ báo sự cố được cho ngựa thuộc khu mình phụ trách.");
            }
        }
    }

    private boolean isCurrentUserVeterinarian() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "Veterinarian".equals(a.getAuthority()));
    }

    // 1. Hàm kích hoạt Khóa y tế (VetLock)
    @Transactional
    public void applyVetLock(VetLockRequestDTO dto) {
        Horse horse = horseRepository.findByIdForUpdate(dto.getHorseId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ngựa với ID: " + dto.getHorseId()));

        // BR_F1_08: SRS cấm khóa ngựa chưa duyệt. Đường khóa này chưa kiểm tra trạng thái duyệt.
        if (Boolean.TRUE.equals(horse.getIsLocked())) {
            throw new com.horsetrack.equinecare.common.exception.ConflictException("Ngựa này hiện đang bị khóa y tế rồi!");
        }

        horse.setIsLocked(true);
        horse.setMedicalRecoveredAt(null);
        horse.setMedicalRecoveryCaseId(null);

        // Chỉ Bác sĩ thú y khóa huấn luyện (MedicalController), kết luận ngựa chấn thương
        if (!"EMERGENCY".equals(horse.getHealthStatus())) horse.setHealthStatus("INJURED");

        horseRepository.save(horse);
        conditionNotifier.onStatus(horse, "INJURED", dto.getReason());

        int cancelled = trainingLockHandler.onHorseLocked(horse, dto.getReason());
        auditTrail.record("VET_LOCK", "Horses", "isLocked=false",
                "isLocked=true, health=" + horse.getHealthStatus() + " | ngựa " + horse.getHorseName() + " (horse_id=" + horse.getHorseId()
                        + ") | hủy " + cancelled + " buổi tập | Lý do: " + dto.getReason());

        log.warn("EMERGENCY VETLOCK: Ngựa ID {} đã bị khóa bởi {} ({})! Lý do: {}", horse.getHorseId(),
                SecurityContextHolder.getContext().getAuthentication().getName(), horse.getHealthStatus(), dto.getReason());
    }

    // 2. Hàm mở khóa y tế (Hồi phục)
    @Transactional
    public void releaseVetLock(Integer horseId) {
        medicalRecoveryService.release(horseId);
    }

    // ==========================================
    // CA KHÁM / SỰ CỐ (bảng Vet_Cases)
    // ==========================================

    /**
     * Hộp thư ca khám. Bác sĩ thú y xem mọi ca; Groom / Trainer chỉ xem các ca do chính mình báo.
     * status = ALL (hoặc bỏ trống) để lấy mọi trạng thái.
     */
    @Transactional(readOnly = true)
    public List<MedicalCaseDTO> getInboxCases(String status) {
        String st = StringUtils.hasText(status) && !"ALL".equalsIgnoreCase(status.trim()) ? status.trim().toUpperCase() : null;
        // BR_F3_01: Người báo chỉ xem ca của mình, bác sĩ xem hộp thư chung.
        Integer reportedById = isCurrentUserVeterinarian() ? null : currentUser().getUserId();
        return vetCaseRepository.search(st, reportedById).stream().map(this::toCaseDTO).collect(Collectors.toList());
    }

    /** Groom / Trainer báo sự cố; Groom chỉ báo được cho ngựa thuộc khu mình phụ trách (SRS màn hình 51). */
    @Transactional
    public MedicalCaseDTO reportCase(CaseReportRequestDTO dto) {
        User reporter = currentUser();
        Horse horse = horseRepository.findByIdForUpdate(dto.getHorseId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ngựa với ID: " + dto.getHorseId()));

        checkReportAccess(horse, reporter);
        boolean isGroom = "Groom".equals(reporter.getRoleName());
        com.horsetrack.equinecare.modules.training.entity.TrainingSession overdueSession = null;
        if (isGroom) {
            var session = currentSession(horse.getHorseId());
            // BR_F3_01: Trong phiên gửi HLV, ngoài phiên hoặc khi HLV quá hạn thì lập ca thú y.
            if (session != null && trainerOverdue(session)) {
                overdueSession = session;
            } else if (session != null) {
                return reportToTrainer(horse, reporter, session, dto);
            }
        }
        String description = dto.getDescription().trim();
        if (overdueSession != null) {
            description = simulationView.overdueDescription(overdueSession, description);
        }

        horse.setMedicalRecoveredAt(null);
        horse.setMedicalRecoveryCaseId(null);
        VetCase vetCase = VetCase.builder()
                .horse(horse)
                .reportedBy(reporter)
                .caseType(dto.getCaseType().trim())
                .description(description)
                .severity(StringUtils.hasText(dto.getSeverity()) ? dto.getSeverity().toUpperCase() : "MEDIUM")
                .source(isGroom ? "GROOM_REPORT" : "TRAINER_REQUEST")
                .trainingDayId(overdueSession == null ? null : overdueSession.getSessionId())
                .status("NEW")
                .reportedAt(LocalDateTime.now())
                .build();
        VetCase saved = vetCaseRepository.saveAndFlush(vetCase);
        // Đọc lại để lấy case_code do DB tự sinh
        entityManager.refresh(saved);
        log.info("Ca khám mới {} cho ngựa {} do {} báo", saved.getCaseCode(), horse.getHorseName(), reporter.getUsername());
        vetCaseAlert.newCase(saved);
        return toCaseDTO(saved);
    }

    private MedicalCaseDTO reportToTrainer(Horse horse, User reporter,
            com.horsetrack.equinecare.modules.training.entity.TrainingSession session, CaseReportRequestDTO dto) {
        User trainer = horse.getAssignedTrainer() != null ? horse.getAssignedTrainer() : session.getTrainingPlan().getHeadTrainer();
        if (trainer == null || Boolean.FALSE.equals(trainer.getIsActive())) {
            throw new IllegalArgumentException("Phiên tập chưa có HLV đang hoạt động phụ trách. Liên hệ Quản lý CLB.");
        }
        String severity = StringUtils.hasText(dto.getSeverity()) ? dto.getSeverity().toUpperCase(java.util.Locale.ROOT) : "MEDIUM";
        String detail = "Groom " + reporter.getFullName() + " báo " + dto.getCaseType().trim()
                + " [" + severity + "]: " + dto.getDescription().trim();
        session.setStatus("PAUSED_PENDING_TRAINER");
        if (session.getPausedAt() == null) session.setPausedAt(LocalDateTime.now());
        String reason = StringUtils.hasText(session.getPausedReason()) ? session.getPausedReason() + " | " + detail : detail;
        session.setPausedReason(reason.substring(0, Math.min(reason.length(), 500)));
        String notes = StringUtils.hasText(session.getNotes()) ? session.getNotes() + " | " + detail : detail;
        session.setNotes(notes.length() > 4000 ? notes.substring(notes.length() - 4000) : notes);
        sessionRepository.saveAndFlush(session);
        appNotifications.push(trainer, "TRAINING_INCIDENT", "Sự cố trong phiên tập của " + horse.getHorseName(),
                detail, "/trainer/sessions/" + session.getSessionId());
        auditTrail.record("REPORT_TRAINING_INCIDENT", "training_sessions", null,
                "session_id=" + session.getSessionId() + " | chờ HLV quyết định | " + detail);
        return MedicalCaseDTO.builder().horseId(horse.getHorseId()).horseName(horse.getHorseName())
                .recipientRole("Trainer").trainingSessionId(session.getSessionId()).source("GROOM_REPORT")
                .status("PAUSED_PENDING_TRAINER").issueType(dto.getCaseType().trim()).severity(severity)
                .description(dto.getDescription().trim()).reportedById(reporter.getUserId())
                .reportedByName(reporter.getFullName()).createdAt(LocalDateTime.now()).build();
    }

    /** Bác sĩ ghi nhận kết quả khám và hướng xử lý: ca chuyển sang MONITORING, gán cho bác sĩ đang đăng nhập. */
    @Transactional
    public MedicalCaseDTO processVetAction(VetActionRequestDTO dto) {
        VetCase vetCase = findCase(dto.getCaseId());
        if ("CLOSED".equals(vetCase.getStatus()) || "CANCELLED".equals(vetCase.getStatus())) {
            throw new IllegalArgumentException("Ca " + vetCase.getCaseCode() + " đã đóng, không thể ghi nhận thêm.");
        }
        String result = "Kết quả khám: " + dto.getVetNotes().trim()
                + (StringUtils.hasText(dto.getTreatmentDirection()) ? " | Hướng xử lý: " + dto.getTreatmentDirection().trim() : "");
        vetCase.setOutcome(result.length() > 1000 ? result.substring(0, 1000) : result);
        vetCase.setAssignedVet(currentUser());
        vetCase.setStatus("MONITORING");
        vetCaseRepository.save(vetCase);
        if (Boolean.FALSE.equals(dto.getRequiresTreatment())) {
            return closeCase(dto.getCaseId(), result + " | Tiếp tục theo dõi tình trạng");
        }
        if (Boolean.TRUE.equals(dto.getRequiresTreatment()) && !Boolean.TRUE.equals(vetCase.getHorse().getIsLocked())) {
            VetLockRequestDTO lock = new VetLockRequestDTO();
            lock.setHorseId(vetCase.getHorse().getHorseId());
            lock.setReason(result);
            applyVetLock(lock);
        }
        return toCaseDTO(vetCase);
    }

    /** Bác sĩ đóng ca khi không cần điều trị thêm (SRS màn hình 60). */
    @Transactional
    public MedicalCaseDTO closeCase(String caseRef, String outcome) {
        VetCase vetCase = findCase(caseRef);
        if ("CLOSED".equals(vetCase.getStatus()) || "CANCELLED".equals(vetCase.getStatus())) {
            throw new IllegalArgumentException("Ca " + vetCase.getCaseCode() + " đã đóng trước đó.");
        }
        TreatmentProtocol openProtocol = protocolRepository.findByCaseId(vetCase.getCaseId()).stream()
                .filter(p -> !PROTOCOL_FINISHED.contains(p.getState()))
                .findFirst()
                .orElse(null);
        if (openProtocol != null) {
            throw new IllegalArgumentException("Phác đồ " + openProtocol.getProtocolCode() + " của ca " + vetCase.getCaseCode()
                    + " chưa hoàn thành (đang " + openProtocol.getState() + "). Hãy kết thúc hoặc hủy phác đồ trước khi đóng ca.");
        }
        vetCase.setStatus("CLOSED");
        vetCase.setOutcome(outcome.trim().length() > 1000 ? outcome.trim().substring(0, 1000) : outcome.trim());
        vetCase.setAssignedVet(vetCase.getAssignedVet() != null ? vetCase.getAssignedVet() : currentUser());
        vetCase.setClosedAt(LocalDateTime.now());
        VetCase saved = vetCaseRepository.save(vetCase);
        appNotifications.push(saved.getHorse().getOwner(), "MEDICAL_CASE_CONCLUDED",
                "Kết luận ca " + saved.getCaseCode(), saved.getOutcome(),
                "/owner/horses/" + saved.getHorse().getHorseId());
        appNotifications.push(saved.getReportedBy(), "MEDICAL_CASE_CONCLUDED",
                "Kết luận ca " + saved.getCaseCode(), saved.getOutcome(),
                "Groom".equals(saved.getReportedBy().getRoleName()) ? "/groom" : "/trainer");
        // Bác sĩ đóng ca mà không khóa huấn luyện: chỉ kết thúc buổi tập đang chờ, giáo án chạy tiếp
        Horse horse = saved.getHorse();
        if (horse != null && !Boolean.TRUE.equals(horse.getIsLocked())) {
            incidentHandler.resolveWaitingVet(horse, false, outcome);
        }
        return toCaseDTO(saved);
    }

    // Nhận mã ca (C-0001) hoặc ID số
    private VetCase findCase(String caseRef) {
        String ref = caseRef == null ? "" : caseRef.trim();
        if (ref.startsWith("#")) {
            ref = ref.substring(1);
        }
        Optional<VetCase> found = vetCaseRepository.findByCaseCode(ref.toUpperCase());
        if (found.isEmpty() && ref.matches("\\d+")) {
            found = vetCaseRepository.findById(Integer.valueOf(ref));
        }
        String shown = ref;
        return found.orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ca khám: " + shown));
    }

    private User currentUser() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy người dùng: " + username));
    }

    private MedicalCaseDTO toCaseDTO(VetCase c) {
        return MedicalCaseDTO.builder()
                .recipientRole("Veterinarian")
                .trainingSessionId(c.getTrainingDayId())
                .caseId(c.getCaseCode())
                .id(c.getCaseId())
                .horseId(c.getHorse().getHorseId())
                .horseName(c.getHorse().getHorseName())
                .source(c.getSource())
                .issueType(c.getCaseType())
                .severity(c.getSeverity())
                .status(c.getStatus())
                .description(c.getDescription())
                .reportedById(c.getReportedBy().getUserId())
                .reportedByName(c.getReportedBy().getFullName())
                .assignedVetName(c.getAssignedVet() != null ? c.getAssignedVet().getFullName() : null)
                .vetResult(c.getOutcome())
                .createdAt(c.getReportedAt())
                .closedAt(c.getClosedAt())
                .build();
    }
}
