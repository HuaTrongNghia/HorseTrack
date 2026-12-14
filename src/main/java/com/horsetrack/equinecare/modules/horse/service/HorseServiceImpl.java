package com.horsetrack.equinecare.modules.horse.service;

import com.horsetrack.equinecare.common.exception.ResourceNotFoundException;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.dto.*;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.entity.HorseRegistration;
import com.horsetrack.equinecare.modules.horse.entity.RegistrationCheck;
import com.horsetrack.equinecare.modules.horse.entity.Stall;
import com.horsetrack.equinecare.modules.horse.repository.HorseRegistrationRepository;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.horse.repository.StallRepository;
import jakarta.persistence.EntityManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class HorseServiceImpl implements HorseService {

    private static final String ROLE_OWNER = "Horse Owner";
    private static final String ROLE_VET = "Veterinarian";
    // 3 mục kiểm tra bắt buộc của hồ sơ (Registration_Checks.check_key)
    // Không còn kiểm tra giấy chứng nhận sức khỏe (đã bỏ khỏi hồ sơ đăng ký)
    private static final Set<String> REQUIRED_CHECKS = Set.of("IDENTITY", "OWNERSHIP");
    private static final BigDecimal CM_PER_HAND = new BigDecimal("10.16");
    /** Mỗi HLV chỉ phụ trách tối đa 5 ngựa. */
    public static final int MAX_HORSES_PER_TRAINER = 5;

    private final HorseRepository horseRepository;
    private final com.horsetrack.equinecare.modules.medical.service.MedicalRecoveryService medicalRecoveryService;
    private final UserRepository userRepository;
    private final StallRepository stallRepository;
    private final HorseRegistrationRepository registrationRepository;
    private final EntityManager entityManager;
    private final com.horsetrack.equinecare.modules.audit.service.AuditTrail auditTrail;
    private final com.horsetrack.equinecare.modules.training.service.TrainingLockHandler trainingLockHandler;
    private final HorseAccessGuard horseAccessGuard;
    private final com.horsetrack.equinecare.modules.training.repository.TrainingPlanRepository trainingPlanRepository;
    private final com.horsetrack.equinecare.modules.notification.service.AppNotificationService appNotifications;
    private final com.horsetrack.equinecare.modules.assignment.service.AssignmentRequestWriter assignmentRequests;
    private final com.horsetrack.equinecare.modules.medical.service.HorseHealthService injuryService;
    private final RegistrationAttachmentService attachmentService;
    private final HorsePhotoService photoService;
    private final com.horsetrack.equinecare.modules.medical.service.HorseConditionNotifier conditionNotifier;
    private final com.horsetrack.equinecare.modules.notification.service.EmailService emailService;

    public HorseServiceImpl(HorseRepository horseRepository, UserRepository userRepository, StallRepository stallRepository,
                            HorseRegistrationRepository registrationRepository, EntityManager entityManager,
                            com.horsetrack.equinecare.modules.audit.service.AuditTrail auditTrail,
                            com.horsetrack.equinecare.modules.training.service.TrainingLockHandler trainingLockHandler,
                            HorseAccessGuard horseAccessGuard,
                            com.horsetrack.equinecare.modules.training.repository.TrainingPlanRepository trainingPlanRepository,
                            com.horsetrack.equinecare.modules.notification.service.AppNotificationService appNotifications,
                            com.horsetrack.equinecare.modules.assignment.service.AssignmentRequestWriter assignmentRequests,
                            com.horsetrack.equinecare.modules.medical.service.HorseHealthService injuryService,
                            RegistrationAttachmentService attachmentService,
                            com.horsetrack.equinecare.modules.medical.service.HorseConditionNotifier conditionNotifier,
                            com.horsetrack.equinecare.modules.notification.service.EmailService emailService,
                            HorsePhotoService photoService,
                            com.horsetrack.equinecare.modules.medical.service.MedicalRecoveryService medicalRecoveryService) {
        this.horseRepository = horseRepository;
        this.medicalRecoveryService = medicalRecoveryService;
        this.userRepository = userRepository;
        this.stallRepository = stallRepository;
        this.registrationRepository = registrationRepository;
        this.entityManager = entityManager;
        this.auditTrail = auditTrail;
        this.trainingLockHandler = trainingLockHandler;
        this.horseAccessGuard = horseAccessGuard;
        this.trainingPlanRepository = trainingPlanRepository;
        this.appNotifications = appNotifications;
        this.assignmentRequests = assignmentRequests;
        this.injuryService = injuryService;
        this.attachmentService = attachmentService;
        this.conditionNotifier = conditionNotifier;
        this.emailService = emailService;
        this.photoService = photoService;
    }

    private boolean currentUserHasRole(String role) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> role.equals(a.getAuthority()));
    }

    private User currentUser() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy người dùng: " + username));
    }

    // Chủ ngựa chỉ được thao tác trên dữ liệu của chính mình; nhân viên CLB không bị giới hạn
    private void checkOwnerAccess(Integer ownerId, String message) {
        // BR_GEN_06: Chủ ngựa chỉ được truy cập hồ sơ ngựa của mình.
        if (currentUserHasRole(ROLE_OWNER) && !currentUser().getUserId().equals(ownerId)) {
            throw new AccessDeniedException(message);
        }
    }

    // Thành tích thi đấu: các giải đã nhập kết quả (Quản lý CLB nhập sau ngày thi)
    private void fillRaceResults(HorseResponseDTO dto) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                SELECT ce.entry_id, ec.competition_name, ec.start_date, ce.rank_position, ce.finish_time_seconds, ce.prize_awarded, ec.race_distance_m,
                       (SELECT COUNT(*) FROM Competition_Entries x WHERE x.competition_id = ce.competition_id AND x.registration_status = 'RESULT_RECORDED') field_size
                FROM Competition_Entries ce JOIN External_Competitions ec ON ec.competition_id = ce.competition_id
                WHERE ce.horse_id = ?1 AND ce.registration_status = 'RESULT_RECORDED'
                ORDER BY ec.start_date DESC, ce.entry_id DESC""")
                .setParameter(1, dto.getHorseId()).getResultList();
        List<HorseResponseDTO.RaceResult> results = rows.stream().map(r -> HorseResponseDTO.RaceResult.builder()
                .proposalId(((Number) r[0]).intValue())
                .tournamentName((String) r[1])
                .raceDate(r[2] instanceof java.sql.Date d ? d.toLocalDate() : (java.time.LocalDate) r[2])
                .rank(r[3] == null ? null : ((Number) r[3]).intValue())
                .finishTimeSeconds((BigDecimal) r[4])
                .prizeAmount((BigDecimal) r[5])
                .distanceM((BigDecimal) r[6])
                .fieldSize(r[7] == null ? null : ((Number) r[7]).intValue())
                .build()).toList();
        dto.setRaceResults(results);
        dto.setRaceCount(results.size());
        dto.setRaceWins((int) results.stream().filter(x -> Integer.valueOf(1).equals(x.getRank())).count());
        dto.setTotalPrize(results.stream().map(HorseResponseDTO.RaceResult::getPrizeAmount).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private Horse findHorse(Integer horseId) {
        return horseRepository.findById(horseId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ngựa với ID: " + horseId));
    }

    private Horse findHorseForUpdate(Integer horseId) {
        return horseRepository.findByIdForUpdate(horseId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ngựa với ID: " + horseId));
    }

    private List<HorseResponseDTO.Caregiver> assignedGrooms(Horse horse) {
        if (horse.getStall() == null || !StringUtils.hasText(horse.getStall().getBarnZone())) {
            return List.of();
        }
        return entityManager.createQuery("""
                SELECT gp FROM GroomProfile gp JOIN FETCH gp.user u
                WHERE u.roleName = 'Groom' AND u.isActive = true AND u.emailVerifiedAt IS NOT NULL
                  AND LOWER(TRIM(gp.assignedBarnZone)) = LOWER(TRIM(:zone))
                ORDER BY u.fullName, u.userId
                """, com.horsetrack.equinecare.modules.auth.entity.GroomProfile.class)
                .setParameter("zone", horse.getStall().getBarnZone()).getResultList().stream()
                .map(gp -> HorseResponseDTO.Caregiver.builder()
                        .userId(gp.getUserId()).fullName(gp.getUser().getFullName()).build())
                .toList();
    }

    private HorseResponseDTO mapToResponseDTO(Horse horse) {
        HorseRegistration latest = registrationRepository.findFirstByHorse_HorseIdOrderByRegistrationIdDesc(horse.getHorseId()).orElse(null);
        if (latest != null && latest.getRegistrationCode() == null) {
            // Hồ sơ vừa tạo trong cùng transaction: đọc lại để lấy registration_code do DB tự sinh
            entityManager.refresh(latest);
        }
        boolean rejected = latest != null && "REJECTED".equals(latest.getStatus());
        return HorseResponseDTO.builder()
                .horseId(horse.getHorseId())
                .horseName(horse.getHorseName())
                .dob(horse.getDob())
                .gender(horse.getGender())
                .breed(horse.getBreed())
                .pedigree(horse.getPedigree())
                .weightKg(horse.getWeightKg())
                .healthStatus(horse.getHealthStatus())
                .isLocked(horse.getIsLocked())
                .medicalRecoveredAt(horse.getMedicalRecoveredAt())
                .prizeSharePct(horse.getPrizeSharePct())
                .ownerId(horse.getOwner().getUserId())
                .ownerName(horse.getOwner().getFullName())
                .ownerPhone(horse.getOwner().getPhone())
                .stallId(horse.getStall() != null ? horse.getStall().getStallId() : null)
                .stallCode(horse.getStall() != null ? horse.getStall().getStallCode() : null)
                .approvalStatus(horse.getApprovalStatus())
                .createdAt(horse.getCreatedAt())
                .horseCode(horse.getHorseCode())
                .color(horse.getColor())
                .photoUrl(photoService.urlIfPresent(horse.getHorseId()))
                .photoInitial(HorsePhotoService.initial(horse.getHorseName()))
                .heightCm(horse.getHeightCm() != null ? horse.getHeightCm()
                        : horse.getHeightHands() != null ? horse.getHeightHands().multiply(CM_PER_HAND).setScale(1, java.math.RoundingMode.HALF_UP) : null)
                .registrationId(latest != null ? latest.getRegistrationId() : null)
                .registrationCode(latest != null ? latest.getRegistrationCode() : null)
                .rejectReason(rejected ? latest.getDecisionNote() : null)
                .allowResubmit(rejected ? latest.getAllowResubmit() : null)
                .assignedTrainerId(horse.getAssignedTrainer() != null ? horse.getAssignedTrainer().getUserId() : null)
                .assignedTrainerName(horse.getAssignedTrainer() != null ? horse.getAssignedTrainer().getFullName() : null)
                .assignedGrooms(assignedGrooms(horse))
                .openPlanName(openPlanName(horse))
                .canChangeTrainer(horse.getStall() != null && openPlanName(horse) == null)
                .canDelete(false)
                .build();
    }

    // ==========================================
    // XEM NGỰA
    // ==========================================

    @Override
    @Transactional(readOnly = true)
    public List<HorseResponseDTO> getMyHorses(Integer ownerId) {
        checkOwnerAccess(ownerId, "Bạn chỉ được xem danh sách ngựa của chính mình");
        if (!userRepository.existsById(ownerId)) {
            throw new ResourceNotFoundException("Không tìm thấy chủ ngựa với ID: " + ownerId);
        }
        return horseRepository.findByOwnerUserId(ownerId).stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<HorseResponseDTO> getAllHorses(int page, int size, String status) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Horse> horsePage;
        Integer trainerId = horseAccessGuard.trainerScopeId();
        if (trainerId != null) {
            // Trainer chỉ thấy ngựa được phân công (đều là ngựa đã duyệt), không thấy hồ sơ chờ duyệt / bị từ chối
            if ("PENDING".equalsIgnoreCase(status) || "REJECTED".equalsIgnoreCase(status)) {
                return Page.empty(pageable);
            }
            return horseRepository.findByAssignedTrainer_UserId(trainerId, pageable).map(this::mapToResponseDTO);
        }
        if ("PENDING".equalsIgnoreCase(status)) {
            horsePage = horseRepository.findPendingApproval(pageable);
        } else if ("APPROVED".equalsIgnoreCase(status)) {
            horsePage = horseRepository.findApproved(pageable);
        } else if ("REJECTED".equalsIgnoreCase(status)) {
            horsePage = horseRepository.findRejected(pageable);
        } else {
            horsePage = horseRepository.findAll(pageable);
        }
        return horsePage.map(this::mapToResponseDTO);
    }

    @Override
    @Transactional(readOnly = true)
    public HorseResponseDTO getHorseDetail(Integer horseId) {
        Horse horse = findHorse(horseId);
        checkOwnerAccess(horse.getOwner().getUserId(), "Bạn không phải chủ của ngựa này");
        horseAccessGuard.checkAssigned(horse);
        HorseResponseDTO dto = mapToResponseDTO(horse);
        dto.setInjuries(injuryService.listForHorse(horse.getHorseId()));
        fillRaceResults(dto);
        return dto;
    }

    @Override
    @Transactional
    public HorseResponseDTO unassignTrainer(Integer horseId) {
        Horse horse = lockTrainerAssignment(horseId, null);
        User previous = horse.getAssignedTrainer();
        if (previous == null) {
            throw new IllegalArgumentException("Ngựa " + horse.getHorseName() + " chưa được phân công HLV.");
        }
        assertNoOpenPlan(horse);
        assignmentRequests.cancelTrainerRequestsForHorse(horseId);
        horse.setAssignedTrainer(null);
        horseRepository.save(horse);
        auditTrail.record("UNASSIGN_TRAINER", "Horses", "assigned_trainer_id=" + previous.getUserId(),
                "assigned_trainer_id=null | ngựa " + horse.getHorseName() + " (horse_id=" + horse.getHorseId() + ")");
        String message = "Quản lý đã bỏ phân công HLV " + previous.getFullName() + " khỏi ngựa " + horse.getHorseName() + ".";
        appNotifications.push(previous, "TRAINER_ASSIGNMENT", "Đã bàn giao ngựa " + horse.getHorseName(), message, "/trainer");
        appNotifications.push(currentUser(), "TRAINER_ASSIGNMENT", "Đã bỏ phân công HLV", message, "/manager");
        return mapToResponseDTO(horse);
    }

    @Override
    public HorseResponseDTO applyTrainerRelease(Integer horseId) {
        throw new IllegalArgumentException("Phân công HLV do quản lý áp dụng trực tiếp, không còn bước HLV xác nhận.");
    }

    @Override
    @Transactional
    public HorseResponseDTO assignTrainer(Integer horseId, HorseAssignTrainerRequestDTO request) {
        // BR_F2.1_06: Phân công HLV có hiệu lực ngay và thông báo cho HLV cũ, mới.
        PreparedTrainer prepared = prepareTrainer(horseId, request.getTrainerId());
        Horse horse = prepared.horse;
        User trainer = prepared.trainer;
        User previous = prepared.previous;
        assignmentRequests.cancelTrainerRequestsForHorse(horseId);
        horse.setAssignedTrainer(trainer);
        horseRepository.save(horse);

        // Phác đồ điều trị và thực đơn dinh dưỡng gắn với ngựa, không đổi theo HLV.
        // Giáo án đang mở đã bị chặn ở prepareTrainer, nên không bàn giao giáo án.
        auditTrail.record("ASSIGN_TRAINER", "Horses",
                previous != null ? "assigned_trainer_id=" + previous.getUserId() : "assigned_trainer_id=null",
                "assigned_trainer_id=" + trainer.getUserId() + " | ngựa " + horse.getHorseName() + " (horse_id=" + horse.getHorseId()
                        + ") | phác đồ và thực đơn giữ theo ngựa");

        String message = "Quản lý đã phân công HLV " + trainer.getFullName() + " phụ trách ngựa " + horse.getHorseName()
                + (previous == null ? "." : ", tiếp nhận từ HLV " + previous.getFullName() + ".") + " Phân công có hiệu lực ngay.";
        if (previous != null) {
            appNotifications.push(previous, "TRAINER_ASSIGNMENT", "Đã bàn giao ngựa " + horse.getHorseName(), message, "/trainer");
        }
        appNotifications.push(trainer, "TRAINER_ASSIGNMENT", "Đã nhận phụ trách ngựa " + horse.getHorseName(), message, "/trainer");
        appNotifications.push(currentUser(), "TRAINER_ASSIGNMENT", "Đã phân công HLV", message, "/manager");
        return mapToResponseDTO(horse);
    }

    @Override
    public HorseResponseDTO applyTrainerAssignment(Integer horseId, Integer trainerId) {
        throw new IllegalArgumentException("Phân công HLV do quản lý áp dụng trực tiếp, không còn bước HLV xác nhận.");
    }

    // Giáo án đang mở (chờ chạy, đang chạy, tạm dừng) của ngựa; null nếu không có
    private String openPlanName(Horse horse) {
        for (String st : com.horsetrack.equinecare.modules.training.service.TrainingPlanActivator.OPEN_PLAN_STATUSES) {
            var plans = trainingPlanRepository.findByHorse_HorseIdAndStatus(horse.getHorseId(), st);
            if (!plans.isEmpty()) {
                return plans.get(0).getPlanName();
            }
        }
        return null;
    }

    private void assertNoOpenPlan(Horse horse) {
        // BR_F2.1_06: Không đổi hoặc gỡ HLV khi ngựa còn giáo án mở.
        for (String st : com.horsetrack.equinecare.modules.training.service.TrainingPlanActivator.OPEN_PLAN_STATUSES) {
            if (!trainingPlanRepository.findByHorse_HorseIdAndStatus(horse.getHorseId(), st).isEmpty()) {
                throw new IllegalArgumentException("Ngựa " + horse.getHorseName() + " đang có giáo án " + st
                        + ". Chỉ chuyển hoặc bỏ HLV khi ngựa không còn giáo án đang mở (chờ chạy, đang chạy, tạm dừng). Hãy hoàn thành hoặc hủy giáo án trước. Phác đồ điều trị và thực đơn dinh dưỡng vẫn giữ theo ngựa.");
            }
        }
    }

    private void assertTrainerCapacity(User trainer, Horse horse) {
        // BR_F2.1_06: Mỗi HLV quản lý tối đa 5 ngựa.
        if (horse.getAssignedTrainer() != null && trainer.getUserId().equals(horse.getAssignedTrainer().getUserId())) {
            return;
        }
        long assigned = horseRepository.countByAssignedTrainer_UserId(trainer.getUserId());
        if (assigned >= MAX_HORSES_PER_TRAINER) {
            throw new IllegalArgumentException("HLV " + trainer.getFullName() + " đã đủ " + MAX_HORSES_PER_TRAINER
                    + " ngựa (đang phụ trách " + assigned + "). Mỗi HLV chỉ quản lý tối đa " + MAX_HORSES_PER_TRAINER
                    + " ngựa. Hãy bỏ bớt ngựa trước khi phân công thêm.");
        }
    }

    private PreparedTrainer prepareTrainer(Integer horseId, Integer trainerId) {
        Horse horse = lockTrainerAssignment(horseId, trainerId);
        if (horse.getStall() == null) {
            throw new IllegalArgumentException("Ngựa " + horse.getHorseName() + " chưa được duyệt và cấp chuồng, chưa thể phân công HLV.");
        }
        User trainer = userRepository.findById(trainerId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy nhân viên với ID: " + trainerId));
        if (!HorseAccessGuard.ROLE_TRAINER.equals(trainer.getRoleName())) {
            throw new IllegalArgumentException("Chỉ được phân công nhân viên có vai trò Trainer (người được chọn có vai trò " + trainer.getRoleName() + ").");
        }
        if (Boolean.FALSE.equals(trainer.getIsActive())) {
            throw new IllegalArgumentException("Tài khoản Trainer " + trainer.getFullName() + " đã bị vô hiệu hóa.");
        }
        // BR_GEN_09: HLV phải xác nhận tài khoản trước khi nhận ngựa.
        com.horsetrack.equinecare.modules.auth.service.StaffAccountService.requireConfirmed(trainer, "phân công phụ trách ngựa");
        User previous = horse.getAssignedTrainer();
        if (previous != null && previous.getUserId().equals(trainer.getUserId())) {
            throw new IllegalArgumentException("Ngựa " + horse.getHorseName() + " đã được phân công cho " + trainer.getFullName() + ".");
        }
        assertNoOpenPlan(horse);
        assertTrainerCapacity(trainer, horse);
        return new PreparedTrainer(horse, trainer, previous);
    }

    private Horse lockTrainerAssignment(Integer horseId, Integer targetTrainerId) {
        Horse snapshot = findHorse(horseId);
        Integer previousId = snapshot.getAssignedTrainer() == null ? null : snapshot.getAssignedTrainer().getUserId();
        // All assignment writers take trainer locks first so the capacity count cannot race another assignment.
        var trainerIds = new java.util.TreeSet<Integer>();
        if (previousId != null) trainerIds.add(previousId);
        if (targetTrainerId != null) trainerIds.add(targetTrainerId);
        for (Integer id : trainerIds) {
            User trainer = userRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy HLV #" + id));
            entityManager.refresh(trainer);
        }
        Horse horse = findHorseForUpdate(horseId);
        entityManager.refresh(horse);
        Integer actualPrevious = horse.getAssignedTrainer() == null ? null : horse.getAssignedTrainer().getUserId();
        if (!java.util.Objects.equals(previousId, actualPrevious)) {
            throw new jakarta.persistence.OptimisticLockException("Phân công vừa thay đổi; vui lòng tải lại trước khi thao tác.");
        }
        return horse;
    }

    // Kết quả duyệt hồ sơ: chuông + email cho chủ ngựa (lỗi gửi email không làm hỏng việc duyệt)
    private void notifyRegistrationResult(User owner, String title, String message, String html) {
        appNotifications.push(owner, "HORSE_REGISTRATION", title, message, "/owner/registrations");
        if (!StringUtils.hasText(owner.getEmail())) {
            return;
        }
        try {
            emailService.sendAsync("HORSE_REGISTRATION", owner.getEmail(), "[HorseTrack] " + title,
                    "<p>Xin chào <b>" + esc(owner.getFullName()) + "</b>,</p>" + html
                            + "<p>Xem chi tiết tại mục Hồ sơ đăng ký ngựa trên HorseTrack.</p>");
        } catch (Exception ex) {
            log.warn("Không gửi được email kết quả duyệt hồ sơ tới {}: {}", owner.getEmail(), ex.getMessage());
        }
    }

    private void notifyTrainerBell(User user, String title, String message) {
        appNotifications.push(user, "TRAINER_ASSIGNMENT", title, message, "/trainer");
    }

    private static String esc(String value) {
        return org.springframework.web.util.HtmlUtils.htmlEscape(value == null ? "" : value);
    }

    private record PreparedTrainer(Horse horse, User trainer, User previous) {
    }

    // ==========================================
    // HỒ SƠ ĐĂNG KÝ: NỘP, DUYỆT, TỪ CHỐI, NỘP LẠI
    // ==========================================

    @Override
    @Transactional
    public HorseResponseDTO registerHorse(HorseRegistrationRequestDTO request) {
        // Chủ ngựa đăng ký cho chính mình (không cần gửi ownerId); Club Manager đăng ký hộ thì phải chọn chủ ngựa
        Integer ownerId = request.getOwnerId();
        if (currentUserHasRole(ROLE_OWNER)) {
            Integer me = currentUser().getUserId();
            if (ownerId != null && !ownerId.equals(me)) {
                throw new AccessDeniedException("Chủ ngựa chỉ được đăng ký ngựa cho chính mình (ownerId phải là userId của bạn)");
            }
            ownerId = me;
        } else if (ownerId == null) {
            throw new IllegalArgumentException("Phải chọn chủ ngựa (ownerId).");
        }
        // BR_F1_02: Tên ngựa không được trùng trong cùng một chủ.
        if (horseRepository.existsByHorseNameAndOwner_UserId(request.getHorseName(), ownerId)) {
            throw new IllegalArgumentException("Bạn đã có ngựa tên '" + request.getHorseName() + "'.");
        }
        Integer finalOwnerId = ownerId;
        User owner = userRepository.findById(ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chủ ngựa với ID: " + finalOwnerId));
        if (!ROLE_OWNER.equals(owner.getRoleName())) {
            throw new IllegalArgumentException("Người dùng ID " + ownerId + " không phải chủ ngựa.");
        }
        // Số điện thoại liên hệ lấy từ hồ sơ chủ ngựa, không nhập lại trên hồ sơ ngựa
        if (!StringUtils.hasText(owner.getPhone())) {
            throw new IllegalArgumentException("Tài khoản chủ ngựa chưa có số điện thoại. Cập nhật tại Hồ sơ cá nhân (PUT /api/v1/account/my-profile) trước khi đăng ký ngựa.");
        }
        BigDecimal heightCm = heightCm(request.getHeightCm(), request.getHeightHands());

        Horse horse = Horse.builder()
                .horseName(request.getHorseName().trim())
                .dob(request.getDob())
                .gender(request.getGender())
                .breed(StringUtils.hasText(request.getBreed()) ? request.getBreed().trim() : "Thoroughbred")
                .pedigree(trimToNull(request.getPedigree()))
                .weightKg(request.getWeightKg())
                .color(trimToNull(request.getColor()))
                .heightCm(heightCm)
                .heightHands(toHands(heightCm))
                .healthStatus("HEALTHY")
                .isLocked(false)
                .prizeSharePct(java.math.BigDecimal.ZERO)
                .createdAt(LocalDateTime.now())
                .owner(owner)
                .build();
        Horse saved = horseRepository.saveAndFlush(horse);

        // Mỗi lần nộp là một hồ sơ chờ Club Manager duyệt
        // BR_F1_03: Hồ sơ đăng ký mới chờ Quản lý CLB duyệt.
        HorseRegistration registration = registrationRepository.saveAndFlush(HorseRegistration.builder()
                .horse(saved)
                .owner(owner)
                .submittedAt(LocalDateTime.now())
                .status("PENDING_REVIEW")
                .firstIssue(trimToNull(request.getNote()))
                .allowResubmit(false)
                .build());
        notifyRegistrationManagers(registration, "Hồ sơ đăng ký ngựa mới");
        // Đọc lại để lấy horse_code và trạng thái hồ sơ do DB tính
        entityManager.refresh(saved);
        return mapToResponseDTO(saved);
    }

    @Override
    @Transactional
    public HorseResponseDTO approveHorse(Integer horseId, HorseApprovalRequestDTO request) {
        Horse horse = findHorseForUpdate(horseId);
        HorseRegistration reg = pendingRegistration(horse);
        if (horse.getStall() != null) {
            throw new IllegalArgumentException("Ngựa này đã được duyệt và cấp chuồng.");
        }

        // Quản lý CLB chỉ duyệt khi hồ sơ có ảnh/tệp giấy tờ sở hữu thật để đối chiếu nội dung
        List<com.horsetrack.equinecare.modules.horse.dto.RegistrationAttachmentDTO> docs =
                attachmentService.byRegistration(List.of(reg.getRegistrationId())).getOrDefault(reg.getRegistrationId(), List.of());
        // BR_F1_07: Chặn duyệt khi thiếu giấy tờ sở hữu. Chưa kiểm tra chứng nhận sức khỏe tại đây.
        if (docs.stream().noneMatch(d -> "OWNERSHIP".equalsIgnoreCase(d.getDocType()))) {
            throw new IllegalArgumentException("Hồ sơ chưa có ảnh/tệp giấy tờ sở hữu. Không thể duyệt khi chưa xem được nội dung giấy tờ; hãy từ chối và cho phép nộp lại.");
        }

        // SRS: chỉ duyệt khi mọi mục kiểm tra đều đạt
        // BR_F1_03: Nếu có checklist, kiểm tra danh tính và sở hữu. SRS còn yêu cầu kiểm tra sức khỏe.
        if (request.getChecks() != null && !request.getChecks().isEmpty()) {
            Set<String> keys = request.getChecks().stream().map(c -> c.getCheckKey().toUpperCase()).collect(Collectors.toSet());
            if (!keys.containsAll(REQUIRED_CHECKS)) {
                throw new IllegalArgumentException("Checklist phải có đủ 2 mục IDENTITY, OWNERSHIP.");
            }
            if (request.getChecks().stream().anyMatch(c -> !Boolean.TRUE.equals(c.getPassed()))) {
                throw new IllegalArgumentException("Chỉ được duyệt khi mọi mục kiểm tra đều đạt. Hãy từ chối hồ sơ nếu có mục chưa đạt.");
            }
        }

        Stall stall = stallRepository.findByIdForUpdate(request.getStallId())
                .orElseThrow(() -> new IllegalArgumentException("Chuồng không hợp lệ hoặc đã có ngựa."));
        // BR_F1_05: Chỉ cấp chuồng trống và sạch khi duyệt hồ sơ.
        if (stallRepository.existsByIdAndHorseIsNotNull(stall.getStallId())) {
            throw new IllegalArgumentException("Chuồng không hợp lệ hoặc đã có ngựa.");
        }
        // F1-05 (BR_18/BR28): chỉ xếp ngựa vào chuồng đã vệ sinh sạch
        if (!"CLEAN".equalsIgnoreCase(stall.getCleanStatus())) {
            throw new IllegalArgumentException("Chuồng " + stall.getStallCode() + " đang ở trạng thái " + stall.getCleanStatus()
                    + ". Chỉ xếp ngựa vào chuồng CLEAN.");
        }
        horse.setStall(stall);
        horseRepository.save(horse);

        User manager = currentUser();
        saveChecks(reg, request.getChecks(), manager);
        reg.setStatus("APPROVED");
        reg.setDecisionNote(trimToNull(request.getNote()) != null ? request.getNote().trim() : "Cấp chuồng " + stall.getStallCode());
        reg.setAllowResubmit(false);
        reg.setDecidedBy(manager);
        reg.setDecidedAt(LocalDateTime.now());
        registrationRepository.saveAndFlush(reg);
        // BR_F1_06: Ghi nhật ký quyết định duyệt hồ sơ.
        auditTrail.record("APPROVE_HORSE", "Horse_Registrations", "PENDING_REVIEW",
                "APPROVED " + reg.getRegistrationCode() + " | ngựa " + horse.getHorseName() + " (horse_id=" + horse.getHorseId() + ") | chuồng " + stall.getStallCode());
        String approvedNote = trimToNull(request.getNote());
        notifyRegistrationResult(horse.getOwner(), "Hồ sơ ngựa " + horse.getHorseName() + " đã được duyệt",
                "Hồ sơ " + reg.getRegistrationCode() + " của ngựa " + horse.getHorseName() + " đã được Quản lý CLB duyệt. Ngựa được cấp chuồng "
                        + stall.getStallCode() + "." + (approvedNote != null ? " Ghi chú: " + approvedNote : ""),
                "<p>Hồ sơ <b>" + esc(reg.getRegistrationCode()) + "</b> của ngựa <b>" + esc(horse.getHorseName()) + "</b> đã được Quản lý CLB <b>duyệt</b>.</p>"
                        + "<p>Chuồng được cấp: <b>" + esc(stall.getStallCode()) + "</b>.</p>"
                        + (approvedNote != null ? "<p>Ghi chú: " + esc(approvedNote) + "</p>" : ""));
        entityManager.refresh(horse);
        return mapToResponseDTO(horse);
    }

    @Override
    @Transactional
    public HorseResponseDTO rejectHorse(Integer horseId, HorseRejectRequestDTO request) {
        Horse horse = findHorseForUpdate(horseId);
        HorseRegistration reg = pendingRegistration(horse);
        if (horse.getStall() != null) {
            throw new IllegalArgumentException("Ngựa đã được cấp chuồng, không thể từ chối hồ sơ.");
        }
        User manager = currentUser();
        saveChecks(reg, request.getChecks(), manager);
        reg.setStatus("REJECTED");
        reg.setDecisionNote(request.getReason().trim());
        reg.setAllowResubmit(Boolean.TRUE.equals(request.getAllowResubmit()));
        reg.setDecidedBy(manager);
        reg.setDecidedAt(LocalDateTime.now());
        registrationRepository.saveAndFlush(reg);
        // BR_F1_06: Ghi nhật ký quyết định từ chối hồ sơ.
        auditTrail.record("REJECT_HORSE", "Horse_Registrations", "PENDING_REVIEW",
                "REJECTED " + reg.getRegistrationCode() + " | ngựa " + horse.getHorseName() + " (horse_id=" + horse.getHorseId() + ") | cho nộp lại: "
                        + reg.getAllowResubmit() + " | Lý do: " + reg.getDecisionNote());
        boolean canResubmit = Boolean.TRUE.equals(reg.getAllowResubmit());
        String resubmitText = canResubmit ? "Bạn được phép chỉnh sửa và nộp lại hồ sơ." : "Hồ sơ này không được nộp lại.";
        notifyRegistrationResult(horse.getOwner(), "Hồ sơ ngựa " + horse.getHorseName() + " bị từ chối",
                "Hồ sơ " + reg.getRegistrationCode() + " của ngựa " + horse.getHorseName() + " bị từ chối. Lý do: " + reg.getDecisionNote() + ". " + resubmitText,
                "<p>Hồ sơ <b>" + esc(reg.getRegistrationCode()) + "</b> của ngựa <b>" + esc(horse.getHorseName()) + "</b> đã bị Quản lý CLB <b>từ chối</b>.</p>"
                        + "<p>Lý do: " + esc(reg.getDecisionNote()).replace("\n", "<br>") + "</p>"
                        + "<p><b>" + resubmitText + "</b></p>");
        entityManager.refresh(horse);
        return mapToResponseDTO(horse);
    }

    @Override
    @Transactional
    public HorseResponseDTO resubmitHorse(Integer horseId, HorseResubmitRequestDTO request) {
        Horse horse = findHorseForUpdate(horseId);
        User owner = currentUser();
        if (!horse.getOwner().getUserId().equals(owner.getUserId())) {
            throw new AccessDeniedException("Bạn chỉ được nộp lại hồ sơ ngựa của chính mình");
        }
        HorseRegistration latest = registrationRepository.findFirstByHorse_HorseIdOrderByRegistrationIdDesc(horseId)
                .orElseThrow(() -> new IllegalArgumentException("Ngựa này chưa có hồ sơ để nộp lại."));
        if (!"REJECTED".equals(latest.getStatus())) {
            throw new IllegalArgumentException("Chỉ nộp lại được hồ sơ đã bị từ chối (hiện tại: " + latest.getStatus() + ").");
        }
        if (!Boolean.TRUE.equals(latest.getAllowResubmit())) {
            throw new IllegalArgumentException("Quản lý CLB không cho phép nộp lại hồ sơ này.");
        }

        if (request.getWeightKg() != null) horse.setWeightKg(request.getWeightKg());
        if (request.getPedigree() != null) horse.setPedigree(trimToNull(request.getPedigree()));
        if (request.getColor() != null) horse.setColor(trimToNull(request.getColor()));
        BigDecimal heightCm = heightCm(request.getHeightCm(), request.getHeightHands());
        if (heightCm != null) {
            horse.setHeightCm(heightCm);
            horse.setHeightHands(toHands(heightCm));
        }
        horseRepository.save(horse);

        HorseRegistration registration = registrationRepository.saveAndFlush(HorseRegistration.builder()
                .horse(horse)
                .owner(owner)
                .submittedAt(LocalDateTime.now())
                .status("PENDING_REVIEW")
                .firstIssue(trimToNull(request.getNote()))
                .allowResubmit(false)
                .build());
        // BR_F1_04: Giữ các giấy tờ đã tải lên khi nộp lại hồ sơ bị từ chối.
        attachmentService.carryForward(latest, registration);
        notifyRegistrationManagers(registration, "Hồ sơ đăng ký ngựa được nộp lại");
        entityManager.refresh(horse);
        return mapToResponseDTO(horse);
    }

    private void notifyRegistrationManagers(HorseRegistration registration, String title) {
        entityManager.refresh(registration);
        Horse horse = registration.getHorse();
        String message = "Hồ sơ " + registration.getRegistrationCode() + " của ngựa " + horse.getHorseName()
                + " (chủ ngựa: " + registration.getOwner().getFullName() + ") đang chờ duyệt.";
        String link = String.format(Locale.ROOT, "/manager/registrations/REG-%04d", horse.getHorseId());
        appNotifications.pushAll(userRepository.findByRoleNameInAndIsActiveTrue(List.of("Club Manager")),
                "HORSE_REGISTRATION", title, message, link);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RegistrationHistoryDTO> getRegistrationHistory(Integer horseId) {
        Horse horse = findHorse(horseId);
        checkOwnerAccess(horse.getOwner().getUserId(), "Bạn không phải chủ của ngựa này");
        List<HorseRegistration> regs = registrationRepository.findByHorse_HorseIdOrderByRegistrationIdDesc(horseId);
        Map<Integer, List<com.horsetrack.equinecare.modules.horse.dto.RegistrationAttachmentDTO>> attachments =
                attachmentService.byRegistration(regs.stream().map(HorseRegistration::getRegistrationId).toList());
        return regs.stream()
                .map(r -> RegistrationHistoryDTO.builder()
                        .registrationId(r.getRegistrationId())
                        .registrationCode(r.getRegistrationCode())
                        .horseId(horse.getHorseId())
                        .horseName(horse.getHorseName())
                        .ownerName(r.getOwner().getFullName())
                        .submittedAt(r.getSubmittedAt())
                        .status(r.getStatus())
                        .ownerNote(r.getFirstIssue())
                        .decisionNote(r.getDecisionNote())
                        .allowResubmit(r.getAllowResubmit())
                        .decidedByName(r.getDecidedBy() != null ? r.getDecidedBy().getFullName() : null)
                        .decidedAt(r.getDecidedAt())
                        .checks(r.getChecks().stream()
                                .map(c -> RegistrationCheckDTO.builder()
                                        .checkKey(c.getId().getCheckKey())
                                        .passed(c.getPassed())
                                        .detail(c.getDetail())
                                        .checkedByName(c.getCheckedBy() != null ? c.getCheckedBy().getFullName() : null)
                                        .checkedAt(c.getCheckedAt())
                                        .build())
                                .collect(Collectors.toList()))
                        .attachments(attachments.getOrDefault(r.getRegistrationId(), List.of()))
                        .build())
                .collect(Collectors.toList());
    }

    // Hồ sơ đang chờ duyệt; ngựa tạo trước khi có bảng hồ sơ thì tạo bù một hồ sơ chờ duyệt
    private HorseRegistration pendingRegistration(Horse horse) {
        HorseRegistration latest = registrationRepository.findFirstByHorse_HorseIdOrderByRegistrationIdDesc(horse.getHorseId()).orElse(null);
        if (latest == null && horse.getStall() == null) {
            return registrationRepository.saveAndFlush(HorseRegistration.builder()
                    .horse(horse).owner(horse.getOwner()).submittedAt(horse.getCreatedAt() != null ? horse.getCreatedAt() : LocalDateTime.now())
                    .status("PENDING_REVIEW").allowResubmit(false).build());
        }
        if (latest == null || !"PENDING_REVIEW".equals(latest.getStatus())) {
            throw new IllegalArgumentException("Hồ sơ của ngựa không ở trạng thái chờ duyệt (hiện tại: "
                    + (latest == null ? "đã duyệt" : latest.getStatus()) + ").");
        }
        return latest;
    }

    private void saveChecks(HorseRegistration reg, List<RegistrationCheckDTO> checks, User manager) {
        if (checks == null) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (RegistrationCheckDTO c : checks) {
            String key = c.getCheckKey().toUpperCase();
            if (!seen.add(key)) {
                throw new IllegalArgumentException("Mục kiểm tra " + key + " bị lặp.");
            }
            RegistrationCheck check = reg.getChecks().stream()
                    .filter(x -> x.getId().getCheckKey().equals(key)).findFirst()
                    .orElseGet(() -> {
                        RegistrationCheck n = RegistrationCheck.builder()
                                .id(new RegistrationCheck.Id(reg.getRegistrationId(), key))
                                .registration(reg).build();
                        reg.getChecks().add(n);
                        return n;
                    });
            check.setPassed(c.getPassed());
            check.setDetail(trimToNull(c.getDetail()));
            check.setCheckedBy(manager);
            check.setCheckedAt(LocalDateTime.now());
        }
    }

    // ==========================================
    // CẬP NHẬT NGỰA
    // ==========================================

    @Override
    @Transactional
    public HorseResponseDTO updateHorse(Integer horseId, HorseUpdateRequestDTO request) {
        Horse horse = findHorseForUpdate(horseId);
        entityManager.refresh(horse);
        horseAccessGuard.checkAssigned(horse);
        if (request.getWeightKg() != null) {
            horse.setWeightKg(request.getWeightKg());
        }
        if (request.getHealthStatus() != null && !request.getHealthStatus().equalsIgnoreCase(horse.getHealthStatus())) {
            // Đánh giá sức khỏe là chuyên môn y tế, chỉ Bác sĩ thú y được thay đổi
            if (!currentUserHasRole(ROLE_VET)) {
                throw new AccessDeniedException("Chỉ Bác sĩ thú y mới được thay đổi trạng thái sức khỏe (healthStatus)");
            }
            String nextStatus = request.getHealthStatus().toUpperCase();
            horse.setHealthStatus(nextStatus);
            horseRepository.save(horse);
            conditionNotifier.onStatus(horse, nextStatus, "Bác sĩ thú y cập nhật trạng thái sức khỏe.");
        }
        if (request.getIsLocked() != null && !request.getIsLocked().equals(horse.getIsLocked())) {
            // Khóa/mở khóa huấn luyện là quyết định y tế, chỉ Bác sĩ thú y được thay đổi
            if (!currentUserHasRole(ROLE_VET)) {
                throw new AccessDeniedException("Chỉ Bác sĩ thú y mới được thay đổi trạng thái khóa huấn luyện (isLocked)");
            }
            if (Boolean.TRUE.equals(request.getIsLocked())) {
                horse.setIsLocked(true);
                horse.setMedicalRecoveredAt(null);
                horse.setMedicalRecoveryCaseId(null);
                horseRepository.save(horse);
                int cancelled = trainingLockHandler.onHorseLocked(horse, "Bác sĩ thú y khóa huấn luyện");
                auditTrail.record("VET_LOCK", "Horses", "isLocked=false", "isLocked=true | ngựa " + horse.getHorseName()
                        + " (horse_id=" + horse.getHorseId() + ") | hủy " + cancelled + " buổi tập");
            } else {
                medicalRecoveryService.release(horseId);
            }
        }
        return mapToResponseDTO(horseRepository.save(horse));
    }

    @Override
    @Transactional
    public void lockHorseTraining(Integer horseId, String reason) {
        Horse horse = findHorseForUpdate(horseId);
        horse.setIsLocked(true);
        horse.setMedicalRecoveredAt(null);
        horse.setMedicalRecoveryCaseId(null);
        horseRepository.save(horse);
    }

    // Chiều cao theo cm; FE cũ gửi heightHands thì đổi sang cm
    private static BigDecimal heightCm(BigDecimal cm, BigDecimal hands) {
        if (cm != null) {
            return cm.setScale(1, java.math.RoundingMode.HALF_UP);
        }
        if (hands == null) {
            return null;
        }
        BigDecimal converted = hands.multiply(CM_PER_HAND).setScale(1, java.math.RoundingMode.HALF_UP);
        if (converted.compareTo(new BigDecimal("120")) < 0 || converted.compareTo(new BigDecimal("205")) > 0) {
            throw new IllegalArgumentException("Chiều cao phải từ 120 đến 205 cm (gửi heightCm theo cm).");
        }
        return converted;
    }

    private static BigDecimal toHands(BigDecimal cm) {
        return cm == null ? null : cm.divide(CM_PER_HAND, 1, java.math.RoundingMode.HALF_UP);
    }

    private static String trimToNull(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }
}
