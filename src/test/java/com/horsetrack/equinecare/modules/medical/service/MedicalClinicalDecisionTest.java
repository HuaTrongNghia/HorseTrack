package com.horsetrack.equinecare.modules.medical.service;

import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.medical.dto.VetActionRequestDTO;
import com.horsetrack.equinecare.modules.medical.entity.VetCase;
import com.horsetrack.equinecare.modules.medical.repository.*;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.training.service.TrainingLockHandler;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import org.junit.jupiter.api.*;
import org.mockito.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MedicalClinicalDecisionTest {
    @Mock HorseRepository horses;
    @Mock UserRepository users;
    @Mock VetCaseRepository cases;
    @Mock TreatmentProtocolRepository protocols;
    @Mock TrainingLockHandler training;
    @Mock com.horsetrack.equinecare.modules.training.service.SessionIncidentHandler incidentHandler;
    @Mock AppNotificationService notifications;
    @Mock AuditTrail audit;
    @Mock HorseConditionNotifier condition;
    @InjectMocks MedicalService service;
    AutoCloseable mocks;
    Horse horse = Horse.builder().horseId(10).horseName("Bão").isLocked(false).build();
    User vet = User.builder().userId(1).roleName("Veterinarian").build();
    VetCase c = VetCase.builder().caseId(7).caseCode("C-0007").horse(horse).status("NEW")
            .reportedBy(User.builder().userId(2).roleName("Groom").build()).build();

    @BeforeEach void setup() {
        mocks = MockitoAnnotations.openMocks(this);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("vet", null, List.of()));
        when(users.findByUsername("vet")).thenReturn(Optional.of(vet));
        when(cases.findByCaseCode("C-0007")).thenReturn(Optional.of(c));
        when(cases.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(horses.findByIdForUpdate(10)).thenReturn(Optional.of(horse));
    }
    @AfterEach void cleanup() throws Exception { SecurityContextHolder.clearContext(); mocks.close(); }

    @Test void noTreatmentConclusionClosesCaseAndNotifiesReporter() {
        service.processVetAction(VetActionRequestDTO.builder().caseId("C-0007")
                .vetNotes("Chưa ghi nhận dấu hiệu cần điều trị").requiresTreatment(false).build());
        assertThat(c.getStatus()).isEqualTo("CLOSED");
        assertThat(c.getOutcome()).contains("Tiếp tục theo dõi");
        assertThat(horse.getIsLocked()).isFalse();
        verify(training, never()).onHorseLocked(any(), any());
        verify(notifications).push(eq(c.getReportedBy()), eq("MEDICAL_CASE_CONCLUDED"), anyString(), anyString(), eq("/groom"));
    }

    @Test void treatmentConclusionActivatesTrainingLockAndInvalidatesOldRecovery() {
        horse.setMedicalRecoveredAt(java.time.LocalDateTime.now().minusDays(1));
        horse.setMedicalRecoveryCaseId(6);
        service.processVetAction(VetActionRequestDTO.builder().caseId("C-0007")
                .vetNotes("Cần điều trị chấn thương").requiresTreatment(true).build());
        assertThat(c.getStatus()).isEqualTo("MONITORING");
        assertThat(horse.getIsLocked()).isTrue();
        assertThat(horse.getMedicalRecoveredAt()).isNull();
        assertThat(horse.getMedicalRecoveryCaseId()).isNull();
        verify(training).onHorseLocked(eq(horse), contains("Cần điều trị"));
    }
}
