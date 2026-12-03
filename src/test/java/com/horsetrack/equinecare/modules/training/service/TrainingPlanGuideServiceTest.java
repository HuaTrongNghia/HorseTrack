package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.service.HorseAccessGuard;
import com.horsetrack.equinecare.modules.notification.entity.AppNotification;
import com.horsetrack.equinecare.modules.notification.repository.AppNotificationRepository;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.training.dto.TrainingPlanGuideRequestDTO;
import com.horsetrack.equinecare.modules.training.entity.TrainingPlan;
import com.horsetrack.equinecare.modules.training.entity.TrainingSession;
import com.horsetrack.equinecare.modules.training.repository.TrainingPlanRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TrainingPlanGuideServiceTest {
    @Mock private TrainingPlanRepository plans;
    @Mock private UserRepository users;
    @Mock private AuditTrail audit;
    @Mock private AppNotificationRepository notifications;

    private final User trainer = User.builder().userId(2).username("trainer").roleName("Trainer").build();
    private final Horse horse = Horse.builder().horseId(3).horseName("Gió").assignedTrainer(trainer).build();
    private final TrainingPlan plan = TrainingPlan.builder().planId(4).planName("Giữ sức").planType("Sức bền")
            .status("ACTIVE").horse(horse).customSummary("Hướng dẫn cũ").build();
    private final TrainingPlanGuideRequestDTO request = new TrainingPlanGuideRequestDTO("Hướng dẫn mới", List.of("Đi bộ"));
    private TrainingPlanGuideService guidance;

    @BeforeEach
    void setUp() {
        guidance = new TrainingPlanGuideService(plans, new HorseAccessGuard(users), audit, new AppNotificationService(notifications, users));
        when(plans.findById(4)).thenReturn(Optional.of(plan));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void trainerUpdatesActivePlanAndNotifiesEachAssignedGroomOnce() {
        signIn(trainer);
        var groom = User.builder().userId(5).roleName("Groom").build();
        var earlierGroom = User.builder().userId(6).roleName("Groom").build();
        plan.addSession(TrainingSession.builder().status("PAUSED_PENDING_TRAINER").assignedTo(groom).build());
        plan.addSession(TrainingSession.builder().status("CONFIRMED").assignedTo(groom).build());
        plan.addSession(TrainingSession.builder().status("COMPLETED").assignedTo(earlierGroom).build());

        var updated = guidance.update(4, request);

        assertThat(updated.getSummary()).isEqualTo("Hướng dẫn mới");
        assertThat(updated.getSteps()).containsExactly("Đi bộ");
        assertThat(plan.getCustomSummary()).isEqualTo("Hướng dẫn mới");
        assertThat(plan.getCustomSteps()).isEqualTo("Đi bộ");
        assertThat(plan.getStatus()).isEqualTo("ACTIVE");
        verify(audit).record(eq("UPDATE_TRAINING_PLAN_GUIDE"), eq("Training_Plans"), contains("Hướng dẫn cũ"), contains("Hướng dẫn mới"));
        var saved = ArgumentCaptor.forClass(AppNotification.class);
        verify(notifications).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(5);
        assertThat(saved.getValue().getPurpose()).isEqualTo("TRAINING_PLAN_GUIDE_UPDATED");
        assertThat(saved.getValue().getLink()).isEqualTo("/groom/sessions");
    }

    @Test
    void trainerCannotUpdateAnotherTrainersPlan() {
        signIn(User.builder().userId(7).username("other").roleName("Trainer").build());

        assertThatThrownBy(() -> guidance.update(4, request)).isInstanceOf(AccessDeniedException.class);
        assertThat(plan.getCustomSummary()).isEqualTo("Hướng dẫn cũ");
        verifyNoInteractions(audit, notifications);
    }

    @Test
    void completedPlanCannotBeEdited() {
        signIn(trainer);
        plan.setStatus("COMPLETED");

        assertThatThrownBy(() -> guidance.update(4, request)).isInstanceOf(IllegalArgumentException.class);
        assertThat(plan.getCustomSummary()).isEqualTo("Hướng dẫn cũ");
        verifyNoInteractions(audit, notifications);
    }

    @Test
    void resubmittingTheSameGuideDoesNotDuplicateAuditOrNotifications() {
        signIn(trainer);
        plan.setCustomSummary("Hướng dẫn mới");
        plan.setCustomSteps("Đi bộ");

        assertThat(guidance.update(4, request).getSteps()).containsExactly("Đi bộ");
        verifyNoInteractions(audit, notifications);
    }

    private void signIn(User user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                user.getUsername(), null, List.of(new SimpleGrantedAuthority(user.getRoleName()))));
        when(users.findByUsername(user.getUsername())).thenReturn(Optional.of(user));
    }
}
