package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.modules.auth.entity.GroomProfile;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.GroomProfileRepository;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.entity.Stall;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.training.dto.TrainingSessionCreateRequestDTO;
import com.horsetrack.equinecare.modules.training.entity.TrainingPlan;
import com.horsetrack.equinecare.modules.training.entity.TrainingPlanPhase;
import com.horsetrack.equinecare.modules.training.repository.TrainingPlanRepository;
import com.horsetrack.equinecare.modules.training.repository.TrainingSessionRepository;
import com.horsetrack.equinecare.modules.training.service.impl.TrainingPlanServiceImpl;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssignedSessionNotificationTest {
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final TrainingSessionRepository sessions = mock(TrainingSessionRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final GroomProfileRepository groomProfiles = mock(GroomProfileRepository.class);
    private final SessionReadingView readings = mock(SessionReadingView.class);
    private final AppNotificationService notifications = mock(AppNotificationService.class);
    private final TrainingPlanServiceImpl service = new TrainingPlanServiceImpl(plans, sessions, mock(HorseRepository.class), users, groomProfiles,
            mock(com.horsetrack.equinecare.modules.horse.service.HorseAccessGuard.class), readings, mock(SessionVetLink.class),
            mock(com.horsetrack.equinecare.modules.care.service.HorseScheduleGuard.class),
            mock(com.horsetrack.equinecare.modules.tournament.service.RaceTrainingGuard.class),
            mock(com.horsetrack.equinecare.modules.audit.service.AuditTrail.class),
            notifications, mock(TrackSlotGuard.class), mock(SimulationView.class));

    private final Horse horse = Horse.builder().horseId(3).horseName("Bolt").stall(Stall.builder().barnZone("A").build()).build();
    private final User groom = User.builder().userId(11).fullName("Groom A").roleName("Groom").isActive(true)
            .emailVerifiedAt(LocalDateTime.now().minusDays(1)).build();
    private final LocalDateTime when = LocalDate.now().plusDays(1).atTime(9, 30);

    private TrainingSessionCreateRequestDTO input() {
        return TrainingSessionCreateRequestDTO.builder().assignedToId(11).sessionDate(when).build();
    }

    private void givenPlanAndGroomInZone(String zone) {
        var plan = TrainingPlan.builder().planId(8).planName("Plan Bolt").status("ACTIVE").horse(horse).startDate(LocalDate.now()).build();
        plan.getPhases().add(TrainingPlanPhase.builder().phaseNo(1).plan(plan).intensity("LOW").trackType("DIRT").durationWeeks(4)
                .distanceM(new BigDecimal("1800")).targetSpeedKmh(BigDecimal.TEN).build());
        when(plans.findById(8)).thenReturn(Optional.of(plan));
        when(users.findByIdForUpdate(11)).thenReturn(Optional.of(groom));
        when(groomProfiles.findById(11)).thenReturn(Optional.of(GroomProfile.builder().assignedBarnZone(zone).build()));
        when(readings.defaultMaxHeartRate()).thenReturn(180);
    }

    @Test
    void assignedGroomGetsABellNotificationLinkingToTheirSessions() {
        givenPlanAndGroomInZone("A");

        service.addTrainingSessionToPlan(8, input());

        verify(sessions).save(any());
        verify(notifications).push(eq(groom), eq("TRAINING_SESSION_ASSIGNED"), contains("Bolt"), contains("09:30"), eq("/groom/sessions"));
    }

    @Test
    void noNotificationWhenTheAssignmentIsRejected() {
        givenPlanAndGroomInZone("B");

        assertThatThrownBy(() -> service.addTrainingSessionToPlan(8, input())).isInstanceOf(IllegalArgumentException.class);

        verify(notifications, never()).push(any(), anyString(), anyString(), anyString(), anyString());
    }
}
