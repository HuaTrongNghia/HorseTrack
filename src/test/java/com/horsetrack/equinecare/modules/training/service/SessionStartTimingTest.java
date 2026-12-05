package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.service.HorseAccessGuard;
import com.horsetrack.equinecare.modules.medical.repository.VetCaseRepository;
import com.horsetrack.equinecare.modules.medical.service.VetCaseAlert;
import com.horsetrack.equinecare.modules.notification.service.*;
import com.horsetrack.equinecare.modules.tournament.service.RaceTrainingGuard;
import com.horsetrack.equinecare.modules.training.dto.SessionExecuteRequestDTO;
import com.horsetrack.equinecare.modules.training.entity.*;
import com.horsetrack.equinecare.modules.training.repository.*;
import com.horsetrack.equinecare.modules.training.service.impl.TrainingExecutionServiceImpl;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SessionStartTimingTest {
    private static final LocalDate DAY = LocalDate.of(2030, 6, 12);
    @Mock TrainingSessionRepository sessions;
    @Mock TrainingPlanRepository plans;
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
    @Mock VetCaseAlert vetAlert;
    @Mock EntityManager em;
    @Mock TrainingPlanLifecycle lifecycle;
    @InjectMocks SessionMonitorService monitor;
    @InjectMocks TrainingExecutionServiceImpl execution;
    private TrainingSession session;

    @BeforeEach
    void setup() {
        var groom = User.builder().userId(5).username("groom").roleName("Groom").build();
        var phase = TrainingPlanPhase.builder().phaseNo(1).durationWeeks(1)
                .distanceM(new BigDecimal("900")).targetSpeedKmh(BigDecimal.TEN).build();
        var plan = TrainingPlan.builder().status("ACTIVE").startDate(DAY).endDate(DAY.plusDays(6))
                .horse(Horse.builder().horseId(3).isLocked(false).build()).phases(List.of(phase)).build();
        session = TrainingSession.builder().sessionId(7).sessionDate(DAY.atTime(15, 0)).status("CONFIRMED")
                .assignedTo(groom).trainingPlan(plan).minHeartRate(60).maxHeartRate(180).build();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("groom", null, List.of()));
        when(users.findByUsername("groom")).thenReturn(Optional.of(groom));
        when(sessions.findByIdForUpdate(7)).thenReturn(Optional.of(session));
    }

    @AfterEach
    void cleanup() { SecurityContextHolder.clearContext(); }

    private void at(LocalDateTime now, Runnable check) {
        try (var times = mockStatic(LocalDateTime.class, CALLS_REAL_METHODS);
             var dates = mockStatic(LocalDate.class, CALLS_REAL_METHODS)) {
            times.when(LocalDateTime::now).thenReturn(now);
            dates.when(LocalDate::now).thenReturn(now.toLocalDate());
            check.run();
        }
    }

    @Test
    void rejectsStartOneSecondBeforeOpeningWithoutChangingSession() {
        at(DAY.atTime(14, 29, 59), () -> assertThatIllegalArgumentException()
                .isThrownBy(() -> monitor.start(7)).withMessageContaining("14:30").withMessageContaining("30 phút"));
        assertThat(session.getStatus()).isEqualTo("CONFIRMED");
        assertThat(session.getStartedAt()).isNull();
        verify(sessions, never()).save(any());
        verifyNoInteractions(activator, audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"14:30:00", "14:30:01", "15:00:00", "16:00:00"})
    void permitsStartAtOpeningOrLaterSameDay(String time) {
        LocalDateTime now = DAY.atTime(LocalTime.parse(time));
        at(now, () -> assertThat(monitor.start(7).getStatus()).isEqualTo("IN_PROGRESS"));
        assertThat(session.getStartedAt()).isEqualTo(now);
        assertThat(session.getSessionDate()).isEqualTo(DAY.atTime(15, 0));
        verify(sessions).save(session);
    }

    @Test
    void stillRejectsPreviousDayEvenWhenWithinThirtyMinutes() {
        session.setSessionDate(DAY.atTime(0, 15));
        at(DAY.minusDays(1).atTime(23, 50), () -> assertThatIllegalArgumentException()
                .isThrownBy(() -> monitor.start(7)).withMessageContaining("đúng ngày"));
        verify(sessions, never()).save(any());
    }

    @Test
    void stillRejectsMedicalLockAtOpening() {
        session.getTrainingPlan().getHorse().setIsLocked(true);
        at(DAY.atTime(14, 30), () -> assertThatIllegalArgumentException()
                .isThrownBy(() -> monitor.start(7)).withMessageContaining("VetLock"));
        verify(sessions, never()).save(any());
    }

    @Test
    void rejectsMissingSchedule() {
        session.setSessionDate(null);
        at(DAY.atTime(14, 30), () -> assertThatIllegalArgumentException()
                .isThrownBy(() -> monitor.start(7)).withMessageContaining("ngày giờ"));
        verify(sessions, never()).save(any());
    }

    @Test
    void directCompletionCannotBypassEarlyStartRestrictionForLegacySession() {
        at(DAY.atTime(14, 29, 59), () -> assertThatIllegalArgumentException()
                .isThrownBy(() -> execution.executeSession(7, new SessionExecuteRequestDTO("COMPLETED", null)))
                .withMessageContaining("14:30"));
        assertThat(session.getStatus()).isEqualTo("CONFIRMED");
        verify(sessions, never()).save(any());
    }

    @Test
    void permitsLegacyDirectCompletionAtOpening() {
        at(DAY.atTime(14, 30), () -> execution.executeSession(7, new SessionExecuteRequestDTO("COMPLETED", null)));
        assertThat(session.getStatus()).isEqualTo("COMPLETED");
    }

    @Test
    void cancellationDoesNotRequireWaitingForStartWindow() {
        at(DAY.atTime(10, 0), () -> execution.executeSession(7, new SessionExecuteRequestDTO("CANCELLED", "Hủy lịch")));
        assertThat(session.getStatus()).isEqualTo("CANCELLED");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void alreadyStartedSessionMayFinishAfterMidnightEvenWithoutLegacyTimestamp(boolean hasTimestamp) {
        session.setStatus("IN_PROGRESS");
        session.setSessionDate(DAY.minusDays(1).atTime(23, 55));
        session.setStartedAt(hasTimestamp ? DAY.minusDays(1).atTime(23, 50) : null);
        at(DAY.atTime(0, 15), () -> execution.executeSession(7, new SessionExecuteRequestDTO("COMPLETED", null)));
        assertThat(session.getStatus()).isEqualTo("COMPLETED");
    }
}
