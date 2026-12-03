package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.common.exception.ResourceNotFoundException;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.horse.service.HorseAccessGuard;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.training.dto.PlanStaffGuideDTO;
import com.horsetrack.equinecare.modules.training.dto.TrainingPlanGuideRequestDTO;
import com.horsetrack.equinecare.modules.training.entity.TrainingPlan;
import com.horsetrack.equinecare.modules.training.entity.TrainingSession;
import com.horsetrack.equinecare.modules.training.repository.TrainingPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TrainingPlanGuideService {
    private final TrainingPlanRepository plans;
    private final HorseAccessGuard horseAccessGuard;
    private final AuditTrail auditTrail;
    private final AppNotificationService appNotifications;

    @Transactional
    public PlanStaffGuideDTO update(Integer planId, TrainingPlanGuideRequestDTO request) {
        if (!horseAccessGuard.isTrainer()) {
            throw new AccessDeniedException("Chỉ HLV phụ trách mới được sửa hướng dẫn giáo án.");
        }
        TrainingPlan plan = plans.findById(planId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giáo án #" + planId));
        horseAccessGuard.checkAssigned(plan.getHorse());
        if (!TrainingPlanActivator.OPEN_PLAN_STATUSES.contains(plan.getStatus())) {
            throw new IllegalArgumentException("Không thể sửa hướng dẫn giáo án đang ở trạng thái " + plan.getStatus() + ".");
        }

        var guide = PlanTypeGuide.require(plan.getPlanType(), request.customSummary(), request.customSteps());
        if (Objects.equals(plan.getCustomSummary(), guide.customSummary())
                && Objects.equals(plan.getCustomSteps(), guide.customSteps())) {
            return PlanTypeGuide.toDto(plan);
        }

        String before = describe(plan);
        plan.setCustomSummary(guide.customSummary());
        plan.setCustomSteps(guide.customSteps());
        auditTrail.record("UPDATE_TRAINING_PLAN_GUIDE", "Training_Plans", before, describe(plan));

        var grooms = plan.getSessions().stream()
                .filter(session -> TrainingPlanActivator.ACTIVE_SESSION_STATUSES.contains(session.getStatus()))
                .map(TrainingSession::getAssignedTo)
                .filter(groom -> groom != null && groom.getUserId() != null && "Groom".equals(groom.getRoleName()))
                .collect(Collectors.toMap(User::getUserId, groom -> groom, (first, next) -> first));
        appNotifications.pushAll(grooms.values(), "TRAINING_PLAN_GUIDE_UPDATED", "Hướng dẫn giáo án đã được cập nhật",
                "HLV đã cập nhật hướng dẫn giáo án \"" + plan.getPlanName() + "\" của ngựa "
                        + plan.getHorse().getHorseName() + ". Hãy xem hướng dẫn mới trước khi tiếp tục buổi tập.",
                "/groom/sessions");

        return PlanTypeGuide.toDto(plan);
    }

    private String describe(TrainingPlan plan) {
        PlanStaffGuideDTO guide = PlanTypeGuide.toDto(plan);
        return "Giáo án #" + plan.getPlanId() + " | " + guide.getSummary() + "\n" + String.join("\n", guide.getSteps());
    }
}
