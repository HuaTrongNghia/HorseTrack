package com.horsetrack.equinecare.modules.training.service.impl;

import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.GroomProfileRepository;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.training.dto.*;
import com.horsetrack.equinecare.modules.training.entity.TrainingPlan;
import com.horsetrack.equinecare.modules.training.entity.TrainingSession;
import com.horsetrack.equinecare.modules.training.repository.TrainingPlanRepository;
import com.horsetrack.equinecare.modules.training.repository.TrainingSessionRepository;
import com.horsetrack.equinecare.modules.training.service.HeartRateRange;
import com.horsetrack.equinecare.modules.training.service.TrainingPlanPhases;
import com.horsetrack.equinecare.modules.training.service.TrainingPlanService;
import lombok.RequiredArgsConstructor;
import com.horsetrack.equinecare.common.exception.ResourceNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TrainingPlanServiceImpl implements TrainingPlanService {

    private final TrainingPlanRepository trainingPlanRepository;
    private final TrainingSessionRepository trainingSessionRepository;
    private final HorseRepository horseRepository;
    private final UserRepository userRepository;
    private final GroomProfileRepository groomProfileRepository;
    private final com.horsetrack.equinecare.modules.horse.service.HorseAccessGuard horseAccessGuard;
    private final com.horsetrack.equinecare.modules.training.service.SessionReadingView sessionReadingView;
    private final com.horsetrack.equinecare.modules.training.service.SessionVetLink sessionVetLink;
    private final com.horsetrack.equinecare.modules.care.service.HorseScheduleGuard scheduleGuard;
    private final com.horsetrack.equinecare.modules.tournament.service.RaceTrainingGuard raceTrainingGuard;
    private final com.horsetrack.equinecare.modules.audit.service.AuditTrail auditTrail;
    private final com.horsetrack.equinecare.modules.notification.service.AppNotificationService appNotifications;
    private final com.horsetrack.equinecare.modules.training.service.TrackSlotGuard trackSlotGuard;
    private final com.horsetrack.equinecare.modules.training.service.SimulationView simulationView;

    // Thời lượng mặc định một buổi tập (bảng chỉ lưu giờ bắt đầu), dùng để kiểm tra trùng giờ
    @org.springframework.beans.factory.annotation.Value("${app.training.session-duration-minutes:60}")
    private long sessionDurationMinutes;

    @Override
    public List<AvailableHorseDTO> getAvailableHorses() {
        // Trainer chỉ thấy ngựa được Club Manager phân công cho mình
        Integer trainerId = horseAccessGuard.trainerScopeId();
        List<Horse> availableHorses = trainerId != null
                ? horseRepository.findAvailableHorsesForTrainer(trainerId)
                : horseRepository.findAvailableHorses();
        return availableHorses.stream()
                .map(horse -> AvailableHorseDTO.builder()
                        .horseId(horse.getHorseId())
                        .horseName(horse.getHorseName())
                        .breed(horse.getBreed())
                        .weightKg(horse.getWeightKg())
                        .build())
                .collect(Collectors.toList());
    }

    @Override
    public DashboardStatsDTO getDashboardStats() {
        LocalDateTime startOfDay = LocalDate.now().atStartOfDay();
        LocalDateTime endOfDay = startOfDay.plusDays(1).minusNanos(1);

        // Trainer: chỉ thống kê trên các ngựa được phân công
        Integer trainerId = horseAccessGuard.trainerScopeId();
        long totalActivePlans = trainerId != null
                ? trainingPlanRepository.countByHorse_AssignedTrainer_UserIdAndStatus(trainerId, "ACTIVE")
                : trainingPlanRepository.countByStatus("ACTIVE");
        long todaysSessions = trainerId != null
                ? trainingSessionRepository.countByTrainingPlan_Horse_AssignedTrainer_UserIdAndSessionDateBetween(trainerId, startOfDay, endOfDay)
                : trainingSessionRepository.countBySessionDateBetween(startOfDay, endOfDay);
        long injuredHorses = trainerId != null
                ? horseRepository.countByAssignedTrainer_UserIdAndHealthStatus(trainerId, "Injured")
                : horseRepository.countByHealthStatus("Injured");

        return DashboardStatsDTO.builder()
                .totalActivePlans(totalActivePlans)
                .todaysSessions(todaysSessions)
                .injuredHorses(injuredHorses)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public ManagerTodayOverviewDTO getManagerTodayOverview() {
        LocalDate today = LocalDate.now();
        LocalDateTime dayStart = today.atStartOfDay();
        LocalDateTime dayEnd = dayStart.plusDays(1);
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();
        LocalDateTime monthEnd = monthStart.plusMonths(1);
        List<ManagerTodaySessionDTO> sessions = trainingSessionRepository.findTodayWithPlanHorse(dayStart, dayEnd).stream()
                .map(s -> {
                    Horse horse = s.getTrainingPlan().getHorse();
                    User trainer = horse.getAssignedTrainer();
                    return ManagerTodaySessionDTO.builder()
                            .sessionId(s.getSessionId())
                            .sessionDate(s.getSessionDate())
                            .horseName(horse.getHorseName())
                            .planName(s.getTrainingPlan().getPlanName())
                            .activityType(s.getActivityType())
                            .trainerName(trainer != null ? trainer.getFullName() : null)
                            .status(s.getStatus())
                            .notes(s.getNotes())
                            .build();
                })
                .collect(Collectors.toList());
        return ManagerTodayOverviewDTO.builder()
                .horseCount((int) horseRepository.countManaged())
                .newHorsesThisMonth((int) horseRepository.countManagedCreatedBetween(monthStart, monthEnd))
                .sessions(sessions)
                .build();
    }

    @Override
    public Page<TrainingPlanSummaryDTO> getTrainingPlans(String status, Pageable pageable) {
        Page<TrainingPlan> plansPage;
        boolean byStatus = status != null && !status.trim().isEmpty();
        // Trainer chỉ thấy giáo án của các ngựa được phân công cho mình
        Integer trainerId = horseAccessGuard.trainerScopeId();
        if (trainerId != null) {
            plansPage = byStatus
                    ? trainingPlanRepository.findByHorse_AssignedTrainer_UserIdAndStatus(trainerId, status.trim(), pageable)
                    : trainingPlanRepository.findByHorse_AssignedTrainer_UserId(trainerId, pageable);
        } else if (byStatus) {
            plansPage = trainingPlanRepository.findByStatus(status, pageable);
        } else {
            plansPage = trainingPlanRepository.findAll(pageable);
        }

        return plansPage.map(plan -> {
            List<TrainingSession> sessions = plan.getSessions();
            double progress = 0.0;
            if (sessions != null && !sessions.isEmpty()) {
                long completed = sessions.stream()
                        .filter(s -> "COMPLETED".equalsIgnoreCase(s.getStatus()))
                        .count();
                // Calculate percentage (0.0 to 100.0)
                progress = (double) completed / sessions.size() * 100.0;
            }
            
            return TrainingPlanSummaryDTO.builder()
                    .planId(plan.getPlanId())
                    .planName(plan.getPlanName())
                    .horseName(plan.getHorse() != null ? plan.getHorse().getHorseName() : null)
                    .startDate(plan.getStartDate())
                    .endDate(plan.getEndDate())
                    .status(plan.getStatus())
                    .progress(progress)
                    .type(plan.getPlanType())
                    .goal(plan.getGoal())
                    .staffGuide(com.horsetrack.equinecare.modules.training.service.PlanTypeGuide.toDto(plan))
                    .phases(TrainingPlanPhases.toDtos(plan, sessionReadingView.defaultMaxHeartRate()))
                    .trackType(planTrack(plan))
                    .canAdjust(canAdjust(plan))
                    .canCancel(canCancel(plan))
                    .canForceCancel(com.horsetrack.equinecare.modules.training.service.TrainingAdminService.canForceCancel(plan))
                    .build();
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<StaffAssignDTO> getAssignableStaff(Integer planId) {
        TrainingPlan plan = findPlan(planId);
        horseAccessGuard.checkAssigned(plan.getHorse());
        String barnZone = horseBarnZone(plan);
        return groomProfileRepository.findActiveGroomsInZone(barnZone).stream()
                .map(gp -> StaffAssignDTO.builder()
                        .userId(gp.getUser().getUserId())
                        .fullName(gp.getUser().getFullName())
                        .roleName(gp.getUser().getRoleName())
                        .barnZone(gp.getAssignedBarnZone())
                        .build())
                .collect(Collectors.toList());
    }

    private TrainingPlan findPlan(Integer planId) {
        return trainingPlanRepository.findById(planId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giáo án với ID: " + planId));
    }

    // Khu chuồng của ngựa trong giáo án; ngựa chưa có chuồng thì không phân công được
    private String horseBarnZone(TrainingPlan plan) {
        Horse horse = plan.getHorse();
        if (horse == null || horse.getStall() == null || horse.getStall().getBarnZone() == null) {
            throw new IllegalArgumentException("Ngựa của giáo án chưa được cấp chuồng nên chưa xác định được khu để phân công Groom.");
        }
        return horse.getStall().getBarnZone().trim();
    }

    @Override
    @Transactional(readOnly = true)
    public TrainingPlanDetailDTO getTrainingPlanDetail(Integer planId) {
        TrainingPlan plan = findPlan(planId);
        horseAccessGuard.checkAssigned(plan.getHorse());

        var readings = sessionReadingView.load(plan.getSessions());
        var caseCodes = sessionVetLink.caseCodes(plan.getSessions().stream().map(TrainingSession::getSessionId).toList());
        var simulated = simulationView.load(plan.getSessions());
        List<TrainingSessionDTO> sessionDTOs = plan.getSessions().stream()
                .map(s -> {
                    com.horsetrack.equinecare.modules.training.service.SessionEvaluationHelper.EvaluationData eval =
                            com.horsetrack.equinecare.modules.training.service.SessionEvaluationHelper.extractEvaluation(s.getNotes());
                    var heartRateRange = sessionReadingView.heartRateRange(s);
                    TrainingSessionDTO dto = TrainingSessionDTO.builder()
                            .sessionId(s.getSessionId())
                            .sessionDate(s.getSessionDate())
                            .activityType(s.getActivityType())
                            .status(s.getStatus())
                            .notes(com.horsetrack.equinecare.modules.training.service.SessionEvaluationHelper.removeEvaluation(s.getNotes()))
                            .assignedToId(s.getAssignedTo() != null ? s.getAssignedTo().getUserId() : null)
                            .assignedToName(s.getAssignedTo() != null ? s.getAssignedTo().getFullName() : null)
                            .evaluationScore(eval != null ? eval.getScore() : null)
                            .evaluationComment(eval != null ? eval.getComment() : null)
                            .evaluatedBy(eval != null ? eval.getBy() : null)
                            .evaluatedAt(eval != null ? eval.getAt() : null)
                            .minHeartRate(heartRateRange.min())
                            .maxHeartRate(heartRateRange.max())
                            .maxSpeedKmh(sessionReadingView.maxSpeedKmh(s))
                            .totalDistanceM(s.getTotalDistanceM())
                            .targetSpeedKmh(s.getTargetSpeedKmh())
                            .segments(com.horsetrack.equinecare.modules.training.service.SessionDistanceTracking.segments(s, readings.get(s.getSessionId())))
                            .monitoringStatus(sessionReadingView.monitoringStatus(s, readings.get(s.getSessionId())))
                            .startedAt(s.getStartedAt())
                            .pausedAt(s.getPausedAt())
                            .pausedReason(s.getPausedReason())
                            .readings(sessionReadingView.phase(readings.get(s.getSessionId()), com.horsetrack.equinecare.modules.training.entity.SessionReading.PHASE_SESSION))
                            .recovery(sessionReadingView.phase(readings.get(s.getSessionId()), com.horsetrack.equinecare.modules.training.entity.SessionReading.PHASE_RECOVERY))
                            .phaseNo(s.getSessionDate() == null ? null : com.horsetrack.equinecare.modules.training.service.TrainingPlanPhases
                                    .phaseOn(plan, s.getSessionDate().toLocalDate()).map(ph -> ph.getPhaseNo()).orElse(null))
                            .vetCaseCode(caseCodes.get(s.getSessionId()))
                            .canForceClose(com.horsetrack.equinecare.modules.training.service.TrainingAdminService.canForceClose(s))
                            .build();
                    simulated.fill(dto, s, readings.get(s.getSessionId()));
                    return dto;
                })
                .collect(Collectors.toList());

        return TrainingPlanDetailDTO.builder()
                .planId(plan.getPlanId())
                .planName(plan.getPlanName())
                .horseId(plan.getHorse() != null ? plan.getHorse().getHorseId() : null)
                .horseName(plan.getHorse() != null ? plan.getHorse().getHorseName() : null)
                .startDate(plan.getStartDate())
                .endDate(plan.getEndDate())
                .goal(plan.getGoal())
                .type(plan.getPlanType())
                .status(plan.getStatus())
                .staffGuide(com.horsetrack.equinecare.modules.training.service.PlanTypeGuide.toDto(plan))
                .phases(TrainingPlanPhases.toDtos(plan, sessionReadingView.defaultMaxHeartRate()))
                .sessions(sessionDTOs)
                .trackType(planTrack(plan))
                .canAdjust(canAdjust(plan))
                .canCancel(canCancel(plan))
                .canForceCancel(com.horsetrack.equinecare.modules.training.service.TrainingAdminService.canForceCancel(plan))
                .build();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addTrainingSessionToPlan(Integer planId, TrainingSessionCreateRequestDTO request) {
        TrainingPlan plan = findPlan(planId);
        horseAccessGuard.checkAssigned(plan.getHorse());

        if ("CANCELLED".equalsIgnoreCase(plan.getStatus()) || "COMPLETED".equalsIgnoreCase(plan.getStatus())) {
            throw new IllegalArgumentException("Không thể thêm buổi tập vào giáo án đã hoàn thành hoặc bị hủy.");
        }

        // BR-03: ngựa đang khóa huấn luyện (VetLock) thì không được xếp lịch tập
        Horse horse = plan.getHorse();
        // BR_F2.1_02: Không xếp buổi mới cho ngựa đang khóa tập.
        if (horse != null && Boolean.TRUE.equals(horse.getIsLocked())) {
            throw new IllegalArgumentException("Ngựa " + horse.getHorseName() + " đang bị khóa huấn luyện (VetLock), không thể xếp lịch tập.");
        }

        // Ngày tập phải nằm trong thời gian của giáo án
        LocalDate day = request.getSessionDate().toLocalDate();
        // BR_F2.1_03: Ngày tập không được trước ngày bắt đầu giáo án.
        if (day.isBefore(plan.getStartDate()) || (plan.getEndDate() != null && day.isAfter(plan.getEndDate()))) {
            throw new IllegalArgumentException("Ngày tập " + day + " nằm ngoài thời gian giáo án (" + plan.getStartDate() + " đến " + plan.getEndDate() + ").");
        }

        // 7 ngày trước giải mà ngựa đã được HLV xác nhận thi: không phân công buổi tập cường độ Cao
        var phase = TrainingPlanPhases.phaseOn(plan, day).orElse(null);
        String dayIntensity = phase != null ? phase.getIntensity() : null;
        raceTrainingGuard.assertAllowed(horse, day, day, dayIntensity, "phân công buổi tập ngày " + day);

        // Người được gán phải là Groom đang hoạt động, phụ trách đúng khu chuồng của ngựa
        // BR_F2.1_04: Chỉ giao buổi tập cho nhân viên đang hoạt động và phụ trách khu của ngựa.
        String barnZone = horseBarnZone(plan);
        // QA H3: khóa dòng Groom để 2 buổi tập phân công song song cho cùng Groom không cùng qua kiểm tra trùng giờ
        User assignee = userRepository.findByIdForUpdate(request.getAssignedToId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy nhân viên với ID: " + request.getAssignedToId()));
        if (!"Groom".equals(assignee.getRoleName())) {
            throw new IllegalArgumentException("Chỉ được phân công buổi tập cho Groom (người được chọn có vai trò " + assignee.getRoleName() + ").");
        }
        if (Boolean.FALSE.equals(assignee.getIsActive())) {
            throw new IllegalArgumentException("Tài khoản Groom " + assignee.getFullName() + " đã bị vô hiệu hóa.");
        }
        // BR_GEN_09: Nhân viên phải xác nhận tài khoản trước khi nhận lịch tập.
        com.horsetrack.equinecare.modules.auth.service.StaffAccountService.requireConfirmed(assignee, "phân công buổi tập");
        String groomZone = groomProfileRepository.findById(assignee.getUserId())
                .map(gp -> gp.getAssignedBarnZone())
                .orElse(null);
        if (groomZone == null || !groomZone.trim().equalsIgnoreCase(barnZone)) {
            throw new IllegalArgumentException("Groom " + assignee.getFullName() + " phụ trách khu '" + (groomZone == null ? "chưa có" : groomZone)
                    + "', không phải khu '" + barnZone + "' của ngựa " + (horse != null ? horse.getHorseName() : "") + ".");
        }

        int maxHeartRate = request.getMaxHeartRate() != null ? request.getMaxHeartRate()
                : phase != null && phase.getHrLimitBpm() != null ? phase.getHrLimitBpm() : sessionReadingView.defaultMaxHeartRate();
        Integer minHeartRate = request.getMinHeartRate() != null ? request.getMinHeartRate()
                : phase != null ? phase.getMinHeartRate() : null;
        HeartRateRange heartRateRange = HeartRateRange.resolve(minHeartRate, maxHeartRate);
        TrainingSession session = TrainingSession.builder()
                .sessionDate(request.getSessionDate())
                .activityType(request.getActivityType())
                .notes(request.getNotes())
                .minHeartRate(heartRateRange.min())
                .maxHeartRate(heartRateRange.max())
                .maxSpeedKmh(request.getMaxSpeedKmh() != null ? request.getMaxSpeedKmh() : sessionReadingView.maxSpeedKmh(new TrainingSession()))
                .status("PENDING")
                .trainingPlan(plan)
                .assignedTo(assignee)
                .build();

        // Ngựa không vừa tập vừa được cho ăn / chăm sóc: việc chăm sóc và bữa ăn của thực đơn đã xếp trước được ưu tiên
        com.horsetrack.equinecare.modules.training.service.SessionDistanceTracking.initialize(session);
        if (horse != null) {
            scheduleGuard.assertSessionSlotFree(horse.getHorseId(), horse.getHorseName(), request.getSessionDate());
        }

        // F21-05 (BR34): một Groom không được có 2 buổi tập giao nhau về khung giờ
        LocalDateTime start = request.getSessionDate();
        // BR_F2.1_05: Kiểm tra lịch trùng của nhân viên theo thời lượng buổi, mặc định 60 phút.
        List<TrainingSession> clashes = trainingSessionRepository.findOverlapping(assignee.getUserId(),
                start.minusMinutes(sessionDurationMinutes), start.plusMinutes(sessionDurationMinutes));
        if (!clashes.isEmpty()) {
            TrainingSession c = clashes.get(0);
            throw new IllegalArgumentException("Groom " + assignee.getFullName() + " đã có buổi tập lúc " + c.getSessionDate()
                    + " (ngựa " + (c.getTrainingPlan().getHorse() != null ? c.getTrainingPlan().getHorse().getHorseName() : "?")
                    + "), trùng khung giờ " + sessionDurationMinutes + " phút với buổi mới.");
        }

        // Mỗi loại đường chỉ một ngựa trong cùng khung giờ buổi tập
        trackSlotGuard.assertFree(plan, horse, start);

        trainingSessionRepository.save(session);
        notifyAssignedGroom(assignee, plan, horse, start);
    }

    // Groom nhận chuông khi được HLV giao buổi tập mới, bấm vào mở danh sách phiên tập để xác nhận
    private void notifyAssignedGroom(User groom, TrainingPlan plan, Horse horse, LocalDateTime start) {
        String horseName = horse != null ? horse.getHorseName() : "ngựa";
        String when = start.format(DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy"));
        String message = "Bạn được giao buổi tập ngựa " + horseName + " lúc " + when
                + " (giáo án \"" + plan.getPlanName() + "\"). Vào Phiên tập được giao để xác nhận buổi tập trước giờ tập.";
        appNotifications.push(groom, "TRAINING_SESSION_ASSIGNED", "Buổi tập mới: " + horseName + " lúc " + when, message, "/groom/sessions");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer createTrainingPlan(TrainingPlanCreateRequestDTO request) {
        // Trainer đang đăng nhập là người phụ trách giáo án
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        User trainer = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy người dùng: " + username));

        // QA H3: khóa dòng ngựa để 2 yêu cầu lập giáo án song song không cùng qua kiểm tra (chỉ mục UX_plan_open_per_horse chặn thêm ở DB)
        Horse horse = horseRepository.findByIdForUpdate(request.getHorseId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ngựa với ID: " + request.getHorseId()));
        // Trainer chỉ lập giáo án cho ngựa được Club Manager phân công cho mình
        horseAccessGuard.checkAssigned(horse);

        if (request.getEndDate() != null && request.getEndDate().isBefore(request.getStartDate())) {
            throw new IllegalArgumentException("Ngày kết thúc (endDate) không được nhỏ hơn ngày bắt đầu (startDate).");
        }
        if (request.getStartDate().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Ngày bắt đầu đã qua. Chọn từ hôm nay trở đi.");
        }
        // Ngựa chưa được duyệt (chưa có chuồng) thì chưa thuộc CLB quản lý
        // BR_F2.1_01: Dùng việc đã cấp chuồng làm dấu hiệu duyệt, chặn ngựa bị khóa hoặc còn giáo án mở.
        if (horse.getStall() == null) {
            throw new IllegalArgumentException("Ngựa chưa được duyệt và cấp chuồng, chưa thể lập giáo án.");
        }
        // Ngựa đang bị khóa y tế (VetLock) thì không được huấn luyện
        if (Boolean.TRUE.equals(horse.getIsLocked())) {
            throw new IllegalArgumentException("Ngựa đang bị khóa y tế (VetLock), không thể lập giáo án huấn luyện.");
        }
        // Mỗi ngựa chỉ có tối đa một giáo án chưa kết thúc (PENDING, ACTIVE hoặc PAUSED do VetLock) tại một thời điểm
        if (trainingPlanRepository.existsByHorse_HorseIdAndStatusIn(horse.getHorseId(), com.horsetrack.equinecare.modules.training.service.TrainingPlanActivator.OPEN_PLAN_STATUSES)) {
            throw new IllegalArgumentException("Ngựa này đang có một giáo án PENDING, ACTIVE hoặc PAUSED. Hãy hoàn thành hoặc hủy giáo án cũ trước.");
        }

        var guide = com.horsetrack.equinecare.modules.training.service.PlanTypeGuide.require(request.getType(), request.getCustomSummary(), request.getCustomSteps());
        TrainingPlan plan = TrainingPlan.builder()
                .planName(request.getPlanName().trim())
                .startDate(request.getStartDate())
                .endDate(request.getEndDate())
                .goal(request.getGoal())
                .planType(guide.type())
                .customSummary(guide.customSummary())
                .customSteps(guide.customSteps())
                // Giáo án mới ở trạng thái chờ; chỉ chạy khi Groom xác nhận buổi tập và tới ngày bắt đầu
                // BR_F2.1_07: Giáo án mới chờ kích hoạt.
                .status(com.horsetrack.equinecare.modules.training.service.TrainingPlanActivator.PLAN_PENDING)
                .createdAt(LocalDateTime.now())
                .horse(horse)
                .headTrainer(trainer)
                .build();
        plan.getPhases().addAll(TrainingPlanPhases.build(plan, request.getPhases(), sessionReadingView.defaultMaxHeartRate()));
        // 7 ngày trước giải mà ngựa đã được HLV xác nhận thi: không có giai đoạn cường độ Cao
        for (var ph : plan.getPhases()) {
            java.time.LocalDate[] range = com.horsetrack.equinecare.modules.training.service.TrainingPlanPhases.rangeOf(plan, ph);
            raceTrainingGuard.assertAllowed(horse, range[0], range[1], ph.getIntensity(), "giao giáo án có giai đoạn " + ph.getPhaseNo());
        }

        return trainingPlanRepository.save(plan).getPlanId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateTrainingPlan(Integer planId, TrainingPlanCreateRequestDTO request) {
        TrainingPlan plan = findPlan(planId);
        Horse horse = plan.getHorse();
        horseAccessGuard.checkAssigned(horse);
        if (horse == null || !horse.getHorseId().equals(request.getHorseId())) {
            throw new IllegalArgumentException("Không đổi ngựa của giáo án. Hủy giáo án này rồi lập giáo án cho ngựa khác.");
        }
        if (!com.horsetrack.equinecare.modules.training.service.TrainingPlanActivator.PLAN_PENDING.equalsIgnoreCase(plan.getStatus())) {
            throw new IllegalArgumentException("Chỉ điều chỉnh được giáo án chưa bắt đầu. Giáo án đang " + plan.getStatus() + ".");
        }
        if (Boolean.TRUE.equals(horse.getIsLocked())) {
            throw new IllegalArgumentException("Ngựa đang bị khóa y tế, không thể điều chỉnh giáo án.");
        }
        if (request.getEndDate() != null && request.getEndDate().isBefore(request.getStartDate())) {
            throw new IllegalArgumentException("Ngày kết thúc (endDate) không được nhỏ hơn ngày bắt đầu (startDate).");
        }
        if (!request.getStartDate().equals(plan.getStartDate()) && request.getStartDate().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Ngày bắt đầu đã qua. Chọn từ hôm nay trở đi hoặc giữ nguyên ngày bắt đầu cũ.");
        }
        boolean staffConfirmed = plan.getSessions().stream().anyMatch(s -> {
            String st = String.valueOf(s.getStatus()).toUpperCase();
            return !"PENDING".equals(st) && !"CANCELLED".equals(st);
        });
        if (staffConfirmed) {
            throw new IllegalArgumentException("Nhân viên đã xác nhận buổi tập của giáo án này, không điều chỉnh được nữa.");
        }
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        for (TrainingSession session : plan.getSessions()) {
            if (!"PENDING".equalsIgnoreCase(session.getStatus()) || session.getSessionDate() == null) {
                continue;
            }
            LocalDate day = session.getSessionDate().toLocalDate();
            if (day.isBefore(request.getStartDate()) || (request.getEndDate() != null && day.isAfter(request.getEndDate()))) {
                throw new IllegalArgumentException("Buổi tập #" + session.getSessionId() + " ngày " + day.format(fmt)
                        + " nằm ngoài khoảng mới. Hủy buổi đó hoặc chọn ngày bao trùm các buổi chưa xác nhận.");
            }
        }

        var guide = com.horsetrack.equinecare.modules.training.service.PlanTypeGuide.require(request.getType(), request.getCustomSummary(), request.getCustomSteps());
        String before = plan.getPlanName() + " | " + plan.getPlanType() + " | " + plan.getStartDate() + " → " + plan.getEndDate();
        plan.setPlanName(request.getPlanName().trim());
        plan.setStartDate(request.getStartDate());
        plan.setEndDate(request.getEndDate());
        plan.setGoal(request.getGoal());
        plan.setPlanType(guide.type());
        plan.setCustomSummary(guide.customSummary());
        plan.setCustomSteps(guide.customSteps());

        String oldTrack = planTrack(plan);
        var phase = plan.getPhases().isEmpty() ? null : plan.getPhases().getFirst();
        int defaultMaxHeartRate = phase != null && phase.getHrLimitBpm() != null
                ? phase.getHrLimitBpm() : sessionReadingView.defaultMaxHeartRate();
        var next = TrainingPlanPhases.build(plan, request.getPhases(), defaultMaxHeartRate).getFirst();
        boolean adjustMinHeartRate = next.getMinHeartRate() != null;
        boolean adjustMaxHeartRate = next.getHrLimitBpm() != null;
        while (plan.getPhases().size() > 1) {
            plan.getPhases().remove(plan.getPhases().size() - 1);
        }
        if (phase == null) {
            plan.getPhases().add(next);
            phase = next;
        } else {
            phase.setPhaseName(next.getPhaseName());
            phase.setDurationWeeks(next.getDurationWeeks());
            phase.setIntensity(next.getIntensity());
            if (next.getDistanceM() != null) {
                phase.setDistanceM(next.getDistanceM());
            }
            if (next.getTargetSpeedKmh() != null) {
                phase.setTargetSpeedKmh(next.getTargetSpeedKmh());
            }
            phase.setTrackType(next.getTrackType());
            phase.setSessionsPerWeek(next.getSessionsPerWeek());
            Integer min = adjustMinHeartRate ? next.getMinHeartRate() : phase.getMinHeartRate();
            Integer max = adjustMaxHeartRate ? next.getHrLimitBpm() : phase.getHrLimitBpm();
            HeartRateRange.resolve(min, max != null ? max : defaultMaxHeartRate);
            phase.setMinHeartRate(min);
            phase.setHrLimitBpm(max);
        }
        // Đổi loại đường: các buổi đã xếp (chờ xác nhận) phải không trùng giờ với ngựa khác trên đường mới
        if (!java.util.Objects.equals(oldTrack, phase.getTrackType())) {
            trainingPlanRepository.saveAndFlush(plan);
            for (TrainingSession session : trainingSessionRepository.findByTrainingPlan_PlanIdAndStatusIn(plan.getPlanId(), List.of("PENDING"))) {
                if (session.getSessionDate() != null) {
                    trackSlotGuard.assertFree(plan, horse, session.getSessionDate());
                }
            }
        }
        java.time.LocalDate[] range = com.horsetrack.equinecare.modules.training.service.TrainingPlanPhases.rangeOf(plan, phase);
        raceTrainingGuard.assertAllowed(horse, range[0], range[1], phase.getIntensity(), "điều chỉnh giáo án");

        String track = com.horsetrack.equinecare.modules.training.service.TrainingPlanPhases.trackLabel(phase.getTrackType());
        for (TrainingSession session : plan.getSessions()) {
            if (!"PENDING".equalsIgnoreCase(session.getStatus()) || session.getStartedAt() != null) {
                continue;
            }
            session.setActivityType(guide.type());
            if ((adjustMinHeartRate || adjustMaxHeartRate) && session.getSessionDate() != null
                    && TrainingPlanPhases.phaseOn(plan, session.getSessionDate().toLocalDate()).orElse(null) == phase) {
                Integer min = adjustMinHeartRate ? phase.getMinHeartRate() : session.getMinHeartRate();
                int max = adjustMaxHeartRate ? phase.getHrLimitBpm() : sessionReadingView.maxHeartRate(session);
                HeartRateRange.resolve(min, max);
                if (adjustMinHeartRate) session.setMinHeartRate(min);
                if (adjustMaxHeartRate) session.setMaxHeartRate(max);
            }
            session.setNotes(rewriteTrackNote(session.getNotes(), track));
        }
        trainingPlanRepository.save(plan);
        notifyAdjustedPlan(plan, guide.type(), track, fmt);
        auditTrail.record("UPDATE_TRAINING_PLAN", "Training_Plans", before,
                plan.getPlanName() + " | " + plan.getPlanType() + " | " + track
                        + " | " + plan.getStartDate() + " → " + plan.getEndDate() + " | giáo án #" + plan.getPlanId());
    }

    // Báo Mã phu có buổi đang chờ xác nhận (mỗi người một lần) để xem lại cách thực hiện trước khi xác nhận
    private void notifyAdjustedPlan(TrainingPlan plan, String type, String track, DateTimeFormatter fmt) {
        String message = "HLV đã điều chỉnh giáo án \"" + plan.getPlanName() + "\" của ngựa " + plan.getHorse().getHorseName()
                + ": loại " + type + ", " + track + ", từ " + plan.getStartDate().format(fmt) + (plan.getEndDate() == null ? "" : " đến " + plan.getEndDate().format(fmt))
                + ". Xem lại cách thực hiện trước khi xác nhận buổi tập.";
        plan.getSessions().stream()
                .filter(s -> "PENDING".equalsIgnoreCase(s.getStatus()))
                .map(TrainingSession::getAssignedTo)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toMap(User::getUserId, u -> u, (a, b) -> a))
                .values()
                .forEach(groom -> appNotifications.push(groom, "TRAINING_PLAN_ADJUSTED", "Giáo án " + plan.getPlanName() + " đã được điều chỉnh", message, "/groom/sessions"));
    }

    private static String rewriteTrackNote(String notes, String track) {
        if (track == null || track.isBlank()) {
            return notes;
        }
        if (notes == null || notes.isBlank()) {
            return track;
        }
        for (String label : java.util.List.of("Cỏ nhân tạo", "Đường đất", "Đường cỏ")) {
            if (notes.startsWith(label)) {
                return track + notes.substring(label.length());
            }
        }
        int mark = notes.indexOf(" · Ghi nhận:");
        if (mark >= 0) {
            return track + notes.substring(mark);
        }
        return notes;
    }

    private static String planTrack(TrainingPlan plan) {
        return plan.getPhases() == null || plan.getPhases().isEmpty() ? null : plan.getPhases().get(0).getTrackType();
    }

    /** HLV điều chỉnh được: giáo án chưa bắt đầu, ngựa không bị khóa, chưa có buổi nào được Mã phu xác nhận (giống updateTrainingPlan) */
    static boolean canAdjust(TrainingPlan plan) {
        if (!com.horsetrack.equinecare.modules.training.service.TrainingPlanActivator.PLAN_PENDING.equalsIgnoreCase(plan.getStatus())
                || (plan.getHorse() != null && Boolean.TRUE.equals(plan.getHorse().getIsLocked()))) {
            return false;
        }
        return plan.getSessions().stream().allMatch(s -> {
            String st = String.valueOf(s.getStatus()).toUpperCase();
            return "PENDING".equals(st) || "CANCELLED".equals(st);
        });
    }

    /** HLV hủy được: giáo án chưa bắt đầu, ngựa không bị khóa, không có buổi đã bắt đầu / đã xong (giống TrainingPlanLifecycle.cancel) */
    static boolean canCancel(TrainingPlan plan) {
        // BR_F2.1_08: Cờ cho phép hủy vẫn chấp nhận buổi CONFIRMED, khác điều kiện của SRS.
        if (!com.horsetrack.equinecare.modules.training.service.TrainingPlanActivator.PLAN_PENDING.equalsIgnoreCase(plan.getStatus())
                || (plan.getHorse() != null && Boolean.TRUE.equals(plan.getHorse().getIsLocked()))) {
            return false;
        }
        return plan.getSessions().stream().allMatch(s -> {
            String st = String.valueOf(s.getStatus()).toUpperCase();
            return "PENDING".equals(st) || "CONFIRMED".equals(st) || "CANCELLED".equals(st);
        });
    }
}
