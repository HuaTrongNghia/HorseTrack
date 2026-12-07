package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.common.exception.ConflictException;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.service.HorseAccessGuard;
import com.horsetrack.equinecare.modules.medical.entity.VetCase;
import com.horsetrack.equinecare.modules.medical.repository.VetCaseRepository;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.training.dto.*;
import com.horsetrack.equinecare.modules.training.entity.*;
import com.horsetrack.equinecare.modules.training.repository.*;
import com.horsetrack.equinecare.modules.training.service.impl.TrainingExecutionServiceImpl;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.mockito.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GroomSessionStopTest {
    @Mock TrainingSessionRepository sessions;
    @Mock TrainingAlertRepository alerts;
    @Mock TrainingPlanAdjustmentRepository adjustments;
    @Mock UserRepository users;
    @Mock VetCaseRepository cases;
    @Mock EntityManager em;
    @Mock AppNotificationService notifications;
    @Mock AuditTrail audit;
    @Mock TrainingPlanLifecycle lifecycle;
    @Mock HorseAccessGuard access;
    @InjectMocks SessionMonitorService monitor;
    @InjectMocks TrainingExecutionServiceImpl execution;
    AutoCloseable mocks;
    GroomSessionStopService service;
    SimulationView view;
    User groom = User.builder().userId(2).roleName("Groom").fullName("Mã phu").build();
    User trainer = User.builder().userId(3).roleName("Trainer").build();
    User vet = User.builder().userId(4).roleName("Veterinarian").build();
    User manager = User.builder().userId(5).roleName("Club Manager").build();
    Horse horse = Horse.builder().horseId(10).horseName("Bão").assignedTrainer(trainer).build();
    TrainingSession session;
    TrainingAlert alert;
    final GroomSessionStopRequestDTO body = new GroomSessionStopRequestDTO("Ngựa chưa ổn định nhịp tim", "HIGH");

    @BeforeEach void setup() {
        mocks = MockitoAnnotations.openMocks(this);
        view = new SimulationView(alerts, adjustments);
        service = new GroomSessionStopService(sessions, alerts, users, cases, em, view, notifications, audit, lifecycle);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("actor", null, List.of()));
        when(users.findByUsername("actor")).thenReturn(Optional.of(groom));
        session = TrainingSession.builder().sessionId(7).assignedTo(groom).simulated(true)
                .trainingPlan(TrainingPlan.builder().horse(horse).headTrainer(trainer).build())
                .status("PAUSED_PENDING_TRAINER").pausedAt(LocalDateTime.now().minusMinutes(11))
                .recoveryState("RECOVERING").consecutiveExceedCount(5).build();
        alert = TrainingAlert.builder().session(session).status("UNSEEN").heartRateBpm(190)
                .speedKmh(BigDecimal.valueOf(45)).minHeartRate(60).maxHeartRate(175).build();
        when(sessions.findByIdForUpdate(7)).thenReturn(Optional.of(session));
        when(alerts.findBySession_SessionIdOrderByAlertIdAsc(7)).thenReturn(List.of(alert));
    }

    @AfterEach void clear() throws Exception {
        SecurityContextHolder.clearContext();
        mocks.close();
    }

    private void successfulCase() {
        when(cases.saveAndFlush(any())).thenAnswer(inv -> {
            VetCase c = inv.getArgument(0); c.setCaseCode("C-0042"); return c;
        });
        when(users.findByRoleNameInAndIsActiveTrue(List.of("Veterinarian"))).thenReturn(List.of(vet));
        when(users.findByRoleNameInAndIsActiveTrue(List.of("Club Manager"))).thenReturn(List.of(manager));
    }

    @Test void tooEarlyReturnsConflictWithoutCreatingCase() {
        session.setPausedAt(LocalDateTime.now().minusMinutes(9));
        assertThatThrownBy(() -> service.stop(7, body)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(cases, notifications);
    }

    @Test void acknowledgedAlertCannotBeEscalatedEvenAfterDeadline() {
        alert.setStatus("ACKNOWLEDGED");
        assertThatThrownBy(() -> service.stop(7, body)).isInstanceOf(ConflictException.class)
                .hasMessage("HLV đã nhận cảnh báo, chờ HLV quyết định");
        assertThat(view.isTrainerOverdue(session, List.of(alert))).isFalse();
        verifyNoInteractions(cases);
    }

    @Test void otherGroomGetsForbidden() {
        session.setAssignedTo(User.builder().userId(9).roleName("Groom").build());
        assertThatThrownBy(() -> service.stop(7, body)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(cases);
    }

    @Test void successfulStopResolvesAlertsCreatesCaseAndNotifiesAllRoles() {
        successfulCase();
        var result = service.stop(7, body);
        assertThat(result.getStatus()).isEqualTo("STOPPED");
        assertThat(result.getCaseCode()).isEqualTo("C-0042");
        assertThat(session.getStoppedBy()).isEqualTo("GROOM");
        assertThat(session.getStopCaseCode()).isEqualTo("C-0042");
        assertThat(session.getRecoveryState()).isNull();
        assertThat(session.getConsecutiveExceedCount()).isZero();
        assertThat(alert.getStatus()).isEqualTo("RESOLVED");
        assertThat(alert.getResolvedAt()).isNotNull();
        var captor = ArgumentCaptor.forClass(VetCase.class);
        verify(cases).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getSource()).isEqualTo("GROOM_REPORT");
        assertThat(captor.getValue().getTrainingDayId()).isEqualTo(7);
        assertThat(captor.getValue().getSeverity()).isEqualTo("HIGH");
        assertThat(captor.getValue().getDescription()).contains(body.description(), "HLV chưa phản hồi", "190", "45", "175");
        verify(notifications).pushAll(eq(List.of(vet)), eq("TRAINING_STOPPED_BY_GROOM"), anyString(), anyString(), eq("/vet/cases"));
        verify(notifications).push(eq(trainer), eq("TRAINING_STOPPED_BY_GROOM"), anyString(), anyString(), eq("/trainer/sessions/7"));
        verify(notifications).pushAll(eq(List.of(manager)), eq("TRAINING_STOPPED_BY_GROOM"), anyString(), anyString(), eq("/manager/training"));
        verify(audit).record(eq("GROOM_STOP_SESSION"), anyString(), eq("status=PAUSED_PENDING_TRAINER"), contains("ca C-0042"));
        assertThatThrownBy(() -> service.stop(7, body)).isInstanceOf(ConflictException.class);
        verify(cases, times(1)).saveAndFlush(any());
    }

    @Test void trainerDecisionsAfterGroomStopAllReturnConflictWithCaseCode() {
        successfulCase();
        service.stop(7, body);
        when(users.findByUsername("actor")).thenReturn(Optional.of(trainer));
        assertThatThrownBy(() -> monitor.resume(7, new SessionResumeRequestDTO())).isInstanceOf(ConflictException.class).hasMessageContaining("C-0042");
        assertThatThrownBy(() -> monitor.acknowledgeAlert(7)).isInstanceOf(ConflictException.class).hasMessageContaining("C-0042");
        assertThatThrownBy(() -> execution.stopSession(7, new SessionStopRequestDTO())).isInstanceOf(ConflictException.class).hasMessageContaining("C-0042");
    }

    @Test void lockedHorseAndNonPausedSessionCannotBeStopped() {
        horse.setIsLocked(true);
        assertThatThrownBy(() -> service.stop(7, body)).isInstanceOf(ConflictException.class);
        horse.setIsLocked(false);
        session.setStatus("IN_PROGRESS");
        assertThatThrownBy(() -> service.stop(7, body)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(cases);
    }

    @Test void dtoUsesSameOverdueRuleAndKeepsStopMetadata() {
        when(alerts.findBySession_SessionIdInOrderByAlertIdAsc(List.of(7))).thenReturn(List.of(alert));
        var dto = new TrainingSessionDTO();
        view.load(List.of(session)).fill(dto, session, List.of());
        assertThat(dto.getCanGroomStop()).isTrue();
        alert.setStatus("ACKNOWLEDGED");
        view.load(List.of(session)).fill(dto, session, List.of());
        assertThat(dto.getCanGroomStop()).isFalse();
        assertThat(dto.getTrainerOverdue()).isFalse();
        session.setStatus("STOPPED"); session.setStoppedBy("GROOM"); session.setStopCaseCode("C-0042");
        view.load(List.of(session)).fill(dto, session, List.of());
        assertThat(dto.getCanGroomStop()).isFalse();
        assertThat(dto.getStoppedBy()).isEqualTo("GROOM");
        assertThat(dto.getStopCaseCode()).isEqualTo("C-0042");
    }

    @Test void trainerCanStillEvaluateAfterGroomStopsSession() {
        successfulCase();
        service.stop(7, body);
        when(users.findByUsername("actor")).thenReturn(Optional.of(trainer));
        execution.evaluateSession(7, new SessionEvaluateRequestDTO(6, "Cần theo dõi thêm"));
        assertThat(SessionEvaluationHelper.extractEvaluation(session.getNotes())).isNotNull();
        assertThat(session.getStoppedBy()).isEqualTo("GROOM");
        assertThat(session.getStatus()).isEqualTo("STOPPED");
    }

    @Test void configurableResponseDeadlineIsHonored() {
        org.springframework.test.util.ReflectionTestUtils.setField(view, "trainerResponseMinutes", 15);
        assertThatThrownBy(() -> service.stop(7, body)).isInstanceOf(ConflictException.class)
                .hasMessageContaining("15 phút");
        assertThat(view.isTrainerOverdue(session, List.of(alert))).isFalse();
        verifyNoInteractions(cases);
    }

    @Test void finishedSimulationRejectsRunningAndRecoveryReadings() {
        session.setStatus("STOPPED");
        var simulation = new HeartRateSimulationService(sessions, null, alerts, adjustments, null, audit);
        assertThatThrownBy(() -> simulation.addReading(session, new SessionReadingRequestDTO(), s -> {}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> simulation.addRecovery(session, new SessionRecoveryRequestDTO()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
