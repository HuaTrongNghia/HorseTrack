package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.service.HorseAccessGuard;
import com.horsetrack.equinecare.modules.training.dto.SessionResumeRequestDTO;
import com.horsetrack.equinecare.modules.training.entity.*;
import com.horsetrack.equinecare.modules.training.repository.*;
import com.horsetrack.equinecare.modules.notification.service.*;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.tournament.service.RaceTrainingGuard;
import com.horsetrack.equinecare.modules.medical.repository.VetCaseRepository;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SessionMonitorDecisionsTest {
    @Mock TrainingSessionRepository sessions;
    @Mock SessionReadingRepository readings;
    @Mock UserRepository users;
    @Mock HorseAccessGuard access;
    @Mock TrainingPlanActivator activator;
    @Mock SessionReadingView view;
    @Mock EmailService email;
    @Mock AppNotificationService notifications;
    @Mock AuditTrail audit;
    @Mock SessionVetLink vetLink;
    @Mock RaceTrainingGuard raceGuard;
    @Mock VetCaseRepository vetCases;
    @InjectMocks SessionMonitorService service;
    User trainer = User.builder().userId(5).username("trainer").roleName("Trainer").fullName("HLV").build();
    Horse horse = Horse.builder().horseId(3).horseName("Bao").isLocked(false).assignedTrainer(trainer).build();
    TrainingSession session = TrainingSession.builder().sessionId(7).status("PAUSED_PENDING_TRAINER")
            .sessionDate(LocalDateTime.now()).trainingPlan(TrainingPlan.builder().horse(horse)
                    .startDate(LocalDate.now()).endDate(LocalDate.now().plusDays(7)).build()).build();

    @BeforeEach void setup() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("trainer",null,List.of()));
        when(users.findByUsername("trainer")).thenReturn(Optional.of(trainer));
        when(sessions.findByIdForUpdate(7)).thenReturn(Optional.of(session));
    }
    @AfterEach void cleanup() { SecurityContextHolder.clearContext(); }
    @Test void trainerCanAdjustAndResumeWithoutAnyRecoveryReading() {
        when(view.maxHeartRate(session)).thenReturn(180);
        SessionResumeRequestDTO request = new SessionResumeRequestDTO();
        request.setNote("Giam cuong do, tiep tuc theo giao an da sua");
        assertThatCode(() -> service.resume(7, request)).doesNotThrowAnyException();
        assertThat(session.getStatus()).isEqualTo("IN_PROGRESS");
        assertThat(session.getNotes()).contains(request.getNote());
    }
    @Test void medicalLockStillBlocksImmediateResume() {
        horse.setIsLocked(true);
        SessionResumeRequestDTO request = new SessionResumeRequestDTO(); request.setNote("Tiep tuc");
        assertThatThrownBy(() -> service.resume(7, request)).isInstanceOf(IllegalArgumentException.class);
        assertThat(session.getStatus()).isEqualTo("PAUSED_PENDING_TRAINER");
    }

    @Test void readingStoresTheCompletedDistanceSegment() {
        trainer.setRoleName("Groom");
        session.setAssignedTo(trainer);
        session.setStatus("IN_PROGRESS");
        session.setTotalDistanceM(new java.math.BigDecimal("900"));
        when(view.maxHeartRate(session)).thenReturn(180);
        when(view.maxSpeedKmh(session)).thenReturn(new java.math.BigDecimal("60"));
        var request = new com.horsetrack.equinecare.modules.training.dto.SessionReadingRequestDTO();
        request.setSegmentNo(1); request.setHeartRate(120); request.setSpeedKmh(java.math.BigDecimal.TEN);
        service.addReading(7,request);
        var captured = ArgumentCaptor.forClass(SessionReading.class);
        verify(readings).save(captured.capture());
        assertThat(captured.getValue().getSegmentNo()).isEqualTo(1);
        assertThat(captured.getValue().getSegmentStartM()).isEqualByComparingTo("0");
        assertThat(captured.getValue().getSegmentEndM()).isEqualByComparingTo("300");
        assertThat(captured.getValue().getThresholdExceeded()).isFalse();
    }
    @Test void adjustmentKeepsCompletedResultsAndUpdatesOnlyUnstartedSessionsInSamePhase() {
        var plan = session.getTrainingPlan();
        var phase = TrainingPlanPhase.builder().phaseNo(1).durationWeeks(2).intensity("MEDIUM")
                .distanceM(new java.math.BigDecimal("900")).targetSpeedKmh(java.math.BigDecimal.TEN).build();
        plan.getPhases().add(phase);
        var future = TrainingSession.builder().sessionId(8).status("CONFIRMED")
                .trainingPlan(plan).maxHeartRate(180).sessionDate(session.getSessionDate().plusDays(1)).build();
        var completed = TrainingSession.builder().sessionId(9).status("COMPLETED")
                .totalDistanceM(new java.math.BigDecimal("900")).maxHeartRate(180)
                .trainingPlan(plan).sessionDate(session.getSessionDate()).build();
        plan.getSessions().addAll(List.of(session,future,completed));
        session.setTotalDistanceM(new java.math.BigDecimal("900"));
        when(view.maxHeartRate(session)).thenReturn(180);
        var request = new SessionResumeRequestDTO(); request.setDistanceM(1200);
        request.setMaxHeartRate(170); request.setTargetSpeedKmh(new java.math.BigDecimal("20")); request.setNote("Dieu chinh");
        service.resume(7,request);
        assertThat(phase.getDistanceM()).isEqualByComparingTo("1200");
        assertThat(future.getTotalDistanceM()).isEqualByComparingTo("1200");
        assertThat(future.getMaxHeartRate()).isEqualTo(170);
        assertThat(completed.getTotalDistanceM()).isEqualByComparingTo("900");
        assertThat(completed.getMaxHeartRate()).isEqualTo(180);
    }
}
