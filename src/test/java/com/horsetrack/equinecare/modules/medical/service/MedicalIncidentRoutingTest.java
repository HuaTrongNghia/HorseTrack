package com.horsetrack.equinecare.modules.medical.service;

import com.horsetrack.equinecare.modules.auth.entity.*;
import com.horsetrack.equinecare.modules.auth.repository.*;
import com.horsetrack.equinecare.modules.horse.entity.*;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.horse.service.HorseAccessGuard;
import com.horsetrack.equinecare.modules.medical.dto.CaseReportRequestDTO;
import com.horsetrack.equinecare.modules.medical.entity.VetCase;
import com.horsetrack.equinecare.modules.medical.repository.VetCaseRepository;
import com.horsetrack.equinecare.modules.training.entity.*;
import com.horsetrack.equinecare.modules.training.repository.TrainingSessionRepository;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MedicalIncidentRoutingTest {
    @Mock HorseRepository horses;
    @Mock UserRepository users;
    @Mock GroomProfileRepository grooms;
    @Mock VetCaseRepository cases;
    @Mock TrainingSessionRepository sessions;
    @Mock HorseAccessGuard access;
    @Mock AppNotificationService notifications;
    @Mock AuditTrail audit;
    @Mock VetCaseAlert alert;
    @Mock EntityManager em;
    @InjectMocks MedicalService service;

    User groom = User.builder().userId(2).username("groom").roleName("Groom").fullName("Mã phu").build();
    User trainer = User.builder().userId(3).roleName("Trainer").fullName("HLV").build();
    Horse horse = Horse.builder().horseId(10).horseName("Bão").assignedTrainer(trainer)
            .stall(Stall.builder().barnZone("A").build()).build();

    @BeforeEach void login() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("groom", null, List.of()));
        when(users.findByUsername("groom")).thenReturn(Optional.of(groom));
        lenient().when(horses.findById(10)).thenReturn(Optional.of(horse));
        when(horses.findByIdForUpdate(10)).thenReturn(Optional.of(horse));
        when(grooms.findById(2)).thenReturn(Optional.of(GroomProfile.builder().assignedBarnZone("A").build()));
    }
    @AfterEach void logout() { SecurityContextHolder.clearContext(); }

    private CaseReportRequestDTO report() {
        return CaseReportRequestDTO.builder().horseId(10).caseType("Đi khập khiễng")
                .severity("HIGH").description("Ngựa đi khập khiễng chân trước").build();
    }

    @Test void runningSessionIsPausedAndOnlyTrainerReceivesIncident() {
        TrainingSession session = TrainingSession.builder().sessionId(7).status("IN_PROGRESS")
                .sessionDate(LocalDateTime.now()).trainingPlan(TrainingPlan.builder().horse(horse).headTrainer(trainer).build()).build();
        when(sessions.findByTrainingPlan_Horse_HorseIdAndStatusInOrderBySessionIdDesc(eq(10), anyCollection())).thenReturn(List.of(session));
        var result = service.reportCase(report());
        verify(horses).findByIdForUpdate(10);
        assertThat(result.getRecipientRole()).isEqualTo("Trainer");
        assertThat(result.getTrainingSessionId()).isEqualTo(7);
        assertThat(result.getCaseId()).isNull();
        assertThat(session.getStatus()).isEqualTo("PAUSED_PENDING_TRAINER");
        assertThat(session.getPausedReason()).contains("Đi khập khiễng", "HIGH", "chân trước");
        verifyNoInteractions(cases, alert);
        verify(notifications).push(eq(trainer), eq("TRAINING_INCIDENT"), anyString(), contains("khập khiễng"), eq("/trainer/sessions/7"));
    }

    @Test void outsideSessionCreatesVeterinaryCase() {
        when(sessions.findByTrainingPlan_Horse_HorseIdAndStatusInOrderBySessionIdDesc(eq(10), anyCollection())).thenReturn(List.of());
        when(cases.saveAndFlush(any())).thenAnswer(invocation -> {
            VetCase c = invocation.getArgument(0); c.setCaseId(42); c.setCaseCode("C-0042"); return c;
        });
        var result = service.reportCase(report());
        assertThat(result.getRecipientRole()).isEqualTo("Veterinarian");
        assertThat(result.getCaseId()).isEqualTo("C-0042");
        verify(alert).newCase(any());
        verifyNoInteractions(notifications);
    }

    @Test void groomCannotReadRoutingOrReportOutsideAssignedZone() {
        when(grooms.findById(2)).thenReturn(Optional.of(GroomProfile.builder().assignedBarnZone("B").build()));
        assertThatThrownBy(() -> service.getIncidentRouting(10)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.reportCase(report())).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(cases, sessions, notifications);
    }
}
