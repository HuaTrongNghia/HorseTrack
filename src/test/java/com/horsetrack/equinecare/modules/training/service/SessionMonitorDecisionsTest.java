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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import com.horsetrack.equinecare.modules.training.dto.SessionReadingRequestDTO;
import com.horsetrack.equinecare.modules.training.dto.SessionRecoveryRequestDTO;
import java.math.BigDecimal;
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
    @Spy SessionReadingView view = new SessionReadingView(mock(SessionReadingRepository.class));
    @Mock EmailService email;
    @Mock AppNotificationService notifications;
    @Mock AuditTrail audit;
    @Mock SessionVetLink vetLink;
    @Mock RaceTrainingGuard raceGuard;
    @Mock VetCaseRepository vetCases;
    @InjectMocks SessionMonitorService service;
    User trainer = User.builder().userId(5).username("trainer").roleName("Trainer").fullName("HLV").build();
    Horse horse = Horse.builder().horseId(3).horseName("Bao").isLocked(false).assignedTrainer(trainer).build();
    TrainingSession session = TrainingSession.builder().sessionId(7).status("PAUSED_PENDING_TRAINER").maxHeartRate(180)
            .sessionDate(LocalDateTime.now()).trainingPlan(TrainingPlan.builder().horse(horse)
                    .startDate(LocalDate.now()).endDate(LocalDate.now().plusDays(7)).build()).build();

    @BeforeEach void setup() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("trainer",null,List.of()));
        when(users.findByUsername("trainer")).thenReturn(Optional.of(trainer));
        when(sessions.findByIdForUpdate(7)).thenReturn(Optional.of(session));
    }
    @AfterEach void cleanup() { SecurityContextHolder.clearContext(); }
    @Test void trainerCanAdjustAndResumeWithoutAnyRecoveryReading() {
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

    @ParameterizedTest
    @CsvSource({"54,HEART_RATE_LOW", "55,", "180,", "181,HEART_RATE_HIGH"})
    void readingPausesOnlyOutsideHeartRateBoundaries(int heartRate, String code) {
        trainer.setRoleName("Groom");
        session.setAssignedTo(trainer);
        session.setStatus("IN_PROGRESS");
        session.setMaxSpeedKmh(BigDecimal.valueOf(60));
        SessionReadingRequestDTO request = new SessionReadingRequestDTO();
        request.setHeartRate(heartRate);
        request.setSpeedKmh(BigDecimal.TEN);

        service.addReading(7, request);

        var captured = ArgumentCaptor.forClass(SessionReading.class);
        verify(readings).save(captured.capture());
        var response = SessionReadingView.toDto(captured.getValue());
        assertThat(response.getMinHeartRate()).isEqualTo(60);
        assertThat(response.getMaxHeartRate()).isEqualTo(180);
        assertThat(response.getAlertReasons()).isEqualTo(code != null ? List.of(code) : List.of());
        assertThat(response.getThresholdExceeded()).isEqualTo(code != null);
        assertThat(session.getStatus()).isEqualTo(code != null ? "PAUSED_PENDING_TRAINER" : "IN_PROGRESS");
    }

    @ParameterizedTest
    @CsvSource({"54,HEART_RATE_LOW", "55,", "180,", "181,HEART_RATE_HIGH"})
    void recoveryUsesSameHeartRateBoundaries(int heartRate, String code) {
        trainer.setRoleName("Groom");
        session.setAssignedTo(trainer);
        SessionRecoveryRequestDTO request = new SessionRecoveryRequestDTO();
        request.setHeartRate(heartRate);

        service.addRecovery(7, request);

        var captured = ArgumentCaptor.forClass(SessionReading.class);
        verify(readings).save(captured.capture());
        var response = SessionReadingView.toDto(captured.getValue());
        assertThat(response.getMinHeartRate()).isEqualTo(60);
        assertThat(response.getMaxHeartRate()).isEqualTo(180);
        assertThat(response.getAlertReasons()).isEqualTo(code != null ? List.of(code) : List.of());
        assertThat(response.getThresholdExceeded()).isEqualTo(code != null);
        assertThat(session.getStatus()).isEqualTo("PAUSED_PENDING_TRAINER");
    }

    @Test void readingStoresTheCompletedDistanceSegment() {
        trainer.setRoleName("Groom");
        session.setAssignedTo(trainer);
        session.setStatus("IN_PROGRESS");
        session.setTotalDistanceM(new java.math.BigDecimal("900"));
        session.setMaxSpeedKmh(BigDecimal.valueOf(60));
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
                .totalDistanceM(new java.math.BigDecimal("900")).minHeartRate(60).maxHeartRate(180)
                .trainingPlan(plan).sessionDate(session.getSessionDate()).build();
        plan.getSessions().addAll(List.of(session,future,completed));
        session.setTotalDistanceM(new java.math.BigDecimal("900"));
        var request = new SessionResumeRequestDTO(); request.setDistanceM(1200);
        request.setMinHeartRate(70);
        request.setMaxHeartRate(170); request.setTargetSpeedKmh(new java.math.BigDecimal("20")); request.setNote("Dieu chinh");
        var response = service.resume(7,request);
        assertThat(response.getMinHeartRate()).isEqualTo(70);
        assertThat(phase.getMinHeartRate()).isEqualTo(70);
        assertThat(phase.getDistanceM()).isEqualByComparingTo("1200");
        assertThat(future.getMinHeartRate()).isEqualTo(70);
        assertThat(future.getTotalDistanceM()).isEqualByComparingTo("1200");
        assertThat(future.getMaxHeartRate()).isEqualTo(170);
        assertThat(completed.getTotalDistanceM()).isEqualByComparingTo("900");
        assertThat(completed.getMinHeartRate()).isEqualTo(60);
        assertThat(completed.getMaxHeartRate()).isEqualTo(180);
    }

    @ParameterizedTest
    @CsvSource({"0,180", "180,180", "60,181"})
    void resumeRejectsInvalidRangesOrAnIncreaseToTheUpperBound(int min, int max) {
        var request = new SessionResumeRequestDTO();
        request.setMinHeartRate(min);
        request.setMaxHeartRate(max);
        request.setNote("Điều chỉnh");
        assertThatThrownBy(() -> service.resume(7, request)).isInstanceOf(IllegalArgumentException.class);
        assertThat(session.getStatus()).isEqualTo("PAUSED_PENDING_TRAINER");
        verify(sessions, never()).save(session);
    }
}
