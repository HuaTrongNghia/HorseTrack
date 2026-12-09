package com.horsetrack.equinecare.modules.medical.service;

import com.horsetrack.equinecare.common.exception.ConflictException;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.finance.entity.Invoice;
import com.horsetrack.equinecare.modules.finance.event.ProtocolPaymentSettledEvent;
import com.horsetrack.equinecare.modules.finance.repository.InvoiceRepository;
import com.horsetrack.equinecare.modules.finance.service.ProtocolPhaseBilling;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.medical.entity.*;
import com.horsetrack.equinecare.modules.medical.repository.*;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.training.service.TrainingLockHandler;
import org.junit.jupiter.api.*;
import org.mockito.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MedicalRecoveryFlowTest {
    @Mock HorseRepository horses;
    @Mock VetCaseRepository cases;
    @Mock TreatmentProtocolRepository protocols;
    @Mock InvoiceRepository invoices;
    @Mock UserRepository users;
    @Mock ProtocolPhaseBilling billing;
    @Mock TrainingLockHandler training;
    @Mock AppNotificationService notifications;
    @Mock AuditTrail audit;
    @Mock TreatmentProtocolMapper mapper;
    @InjectMocks MedicalRecoveryService service;
    AutoCloseable mocks;
    User vet = User.builder().userId(1).roleName("Veterinarian").build();
    User owner = User.builder().userId(2).roleName("Horse Owner").build();
    Horse horse = Horse.builder().horseId(10).horseName("Bão").owner(owner).isLocked(true).build();
    VetCase c = VetCase.builder().caseId(7).caseCode("C-0007").horse(horse).status("MONITORING").build();
    TreatmentProtocol protocol = TreatmentProtocol.builder().protocolId(12).protocolCode("PD-0012")
            .horse(horse).caseId(7).state("COMPLETED").build();
    Invoice invoice = Invoice.builder().invoiceId(9).invoiceCode("GD-000012-01").horse(horse)
            .finalPayableAmount(BigDecimal.valueOf(100)).paymentStatus("UNPAID").dueDate(LocalDate.now()).build();

    @BeforeEach void setup() {
        mocks = MockitoAnnotations.openMocks(this);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("vet", null, List.of()));
        when(users.findByUsername("vet")).thenReturn(Optional.of(vet));
        when(horses.findByIdForUpdate(10)).thenReturn(Optional.of(horse));
        when(cases.findByCaseCode("C-0007")).thenReturn(Optional.of(c));
        when(cases.findByIdForUpdate(7)).thenReturn(Optional.of(c));
        when(cases.findById(7)).thenReturn(Optional.of(c));
        when(cases.findFirstByHorse_HorseIdAndStatusNotOrderByCaseIdDesc(10, "CANCELLED")).thenReturn(Optional.of(c));
        when(protocols.search(null, 10)).thenReturn(List.of(protocol));
        when(protocols.findByCaseId(7)).thenReturn(List.of(protocol));
        when(protocols.findById(12)).thenReturn(Optional.of(protocol));
        when(invoices.findByInvoiceCodeStartingWithAndPaymentStatusNotOrderByInvoiceIdDesc("GD-000012-", "CANCELLED"))
                .thenReturn(List.of(invoice));
        when(billing.hasOutstandingBalance(protocol)).thenAnswer(inv -> invoice.isOpen());
        when(mapper.toDTO(protocol, true)).thenReturn(com.horsetrack.equinecare.modules.medical.dto.TreatmentProtocolDTO.builder()
                .protocolId(12).build());
    }

    @AfterEach void clear() throws Exception {
        SecurityContextHolder.clearContext(); mocks.close();
    }

    @Test void recoveredHorseKeepsTrainingLockUntilCaseDebtIsSettled() {
        var result = service.confirm("C-0007", "Ngựa đã hồi phục hoàn toàn");
        assertThat(result.trainingLocked()).isTrue();
        assertThat(result.clearanceStatus()).isEqualTo("WAITING_PAYMENT");
        assertThat(result.totalOutstanding()).isEqualByComparingTo("100");
        assertThat(horse.getMedicalRecoveredAt()).isNotNull();
        assertThat(horse.getMedicalRecoveryCaseId()).isEqualTo(7);
        assertThat(c.getStatus()).isEqualTo("CLOSED");
        verify(training, never()).onHorseUnlocked(any());
    }

    @Test void verifiedPaymentAfterRecoveryClearsOnceAndSendsFinalSummary() {
        service.confirm("C-0007", "Ngựa đã hồi phục hoàn toàn");
        invoice.setPaymentStatus("PAID");
        service.afterPayment(new ProtocolPaymentSettledEvent(12));
        service.afterPayment(new ProtocolPaymentSettledEvent(12));
        assertThat(horse.getIsLocked()).isFalse();
        verify(training, times(1)).onHorseUnlocked(horse);
        verify(notifications, times(1)).push(eq(owner), eq("MEDICAL_CASE_SUMMARY"), anyString(), anyString(), anyString());
    }

    @Test void payingBeforeClinicalConfirmationCannotUnlockHorse() {
        invoice.setPaymentStatus("PAID");
        service.afterPayment(new ProtocolPaymentSettledEvent(12));
        assertThat(horse.getIsLocked()).isTrue();
        assertThat(horse.getMedicalRecoveredAt()).isNull();
        verifyNoInteractions(training);
    }

    @Test void ongoingTreatmentBlocksRecoveryEvenWhenPaid() {
        protocol.setState("IN_TREATMENT");
        invoice.setPaymentStatus("PAID");
        assertThatThrownBy(() -> service.confirm("C-0007", "Ngựa đã hồi phục hoàn toàn"))
                .isInstanceOf(ConflictException.class);
        assertThat(horse.getMedicalRecoveredAt()).isNull();
    }

    @Test void differentOpenMedicalCasePreventsUnlock() {
        invoice.setPaymentStatus("PAID");
        when(cases.findByHorse_HorseIdAndStatusNotIn(10, List.of("CLOSED", "CANCELLED")))
                .thenReturn(List.of(VetCase.builder().caseId(8).status("NEW").build()));
        var result = service.confirm("C-0007", "Ngựa đã hồi phục ca hiện tại");
        assertThat(result.trainingLocked()).isTrue();
        assertThat(result.clearanceStatus()).isEqualTo("WAITING_MEDICAL_CLEARANCE");
        verifyNoInteractions(training);
    }

    @Test void unrelatedHistoricalCaseDebtDoesNotBlockThisCasesClearance() {
        var old = TreatmentProtocol.builder().protocolId(11).caseId(6).state("COMPLETED").horse(horse).build();
        when(protocols.search(null, 10)).thenReturn(List.of(protocol, old));
        when(billing.hasOutstandingBalance(old)).thenReturn(true);
        invoice.setPaymentStatus("PAID");
        var result = service.confirm("C-0007", "Ngựa đã hồi phục hoàn toàn");
        assertThat(result.trainingLocked()).isFalse();
        verify(billing, never()).hasOutstandingBalance(old);
    }

    @Test void overdueDebtHasMedicalFreezeAndEmergencyStillHasActualDebt() {
        invoice.setDueDate(LocalDate.now().minusDays(1));
        when(billing.isEmergency(protocol)).thenReturn(true);
        var result = service.confirm("C-0007", "Ngựa đã qua tình trạng cấp cứu");
        assertThat(result.clearanceStatus()).isEqualTo("MEDICAL_FREEZE");
        assertThat(horse.getIsLocked()).isTrue();
        assertThat(result.totalOutstanding()).isEqualByComparingTo("100");
    }

    @Test void ownerCanOnlyReadOwnCaseAndCannotConfirmRecovery() {
        when(users.findByUsername("vet")).thenReturn(Optional.of(owner));
        assertThat(service.getSummary("C-0007").caseId()).isEqualTo(7);
        assertThatThrownBy(() -> service.confirm("C-0007", "Ngựa đã hồi phục hoàn toàn"))
                .isInstanceOf(AccessDeniedException.class);
        when(users.findByUsername("vet")).thenReturn(Optional.of(User.builder().userId(3).roleName("Horse Owner").build()));
        assertThatThrownBy(() -> service.getSummary("C-0007")).isInstanceOf(AccessDeniedException.class);
    }

    @Test void historicalPaidCaseCannotReplaceCurrentUnpaidRecoveryScope() {
        service.confirm("C-0007", "Ngựa đã hồi phục hoàn toàn");
        var historical = VetCase.builder().caseId(6).caseCode("C-0006").horse(horse).status("CLOSED").build();
        when(cases.findByCaseCode("C-0006")).thenReturn(Optional.of(historical));
        when(cases.findByIdForUpdate(6)).thenReturn(Optional.of(historical));
        assertThatThrownBy(() -> service.confirm("C-0006", "Ngựa đã hồi phục từ trước"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("ca hiện tại");
        assertThat(horse.getIsLocked()).isTrue();
        assertThat(horse.getMedicalRecoveryCaseId()).isEqualTo(7);
        verifyNoInteractions(training);
    }

    @Test void directUnlockCannotBypassRecoveryConfirmation() {
        invoice.setPaymentStatus("PAID");
        assertThatThrownBy(() -> service.release(10)).isInstanceOf(ConflictException.class)
                .hasMessageContaining("xác nhận hồi phục");
        assertThat(horse.getIsLocked()).isTrue();
    }
}
