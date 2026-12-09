package com.horsetrack.equinecare.modules.finance.service;

import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.finance.entity.Invoice;
import com.horsetrack.equinecare.modules.finance.event.ProtocolPaymentSettledEvent;
import com.horsetrack.equinecare.modules.finance.repository.InvoiceRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.inventory.repository.StockHoldRepository;
import com.horsetrack.equinecare.modules.medical.entity.*;
import com.horsetrack.equinecare.modules.medical.repository.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProtocolPhaseBillingTest {
    private final InvoiceRepository invoices = mock(InvoiceRepository.class);
    private final TreatmentProtocolRepository protocols = mock(TreatmentProtocolRepository.class);
    private final ProtocolProgressNoteRepository notes = mock(ProtocolProgressNoteRepository.class);
    private final InvoiceService notifier = mock(InvoiceService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ProtocolPhaseBilling billing = new ProtocolPhaseBilling(invoices, protocols,
            mock(VetCaseRepository.class), mock(StockHoldRepository.class), notes, notifier,
            mock(RefundService.class), mock(AuditTrail.class), events, mock(EntityManager.class));
    private final List<Invoice> stored = new ArrayList<>();
    private final List<ProtocolProgressNote> progress = new ArrayList<>();
    private TreatmentProtocol protocol;

    @BeforeEach
    void setUp() {
        User owner = User.builder().userId(1).build();
        protocol = TreatmentProtocol.builder().protocolId(7).protocolCode("PD-0007")
                .state("STOCK_AVAILABLE").vet(owner)
                .horse(Horse.builder().horseId(2).horseName("Horse").owner(owner).build()).build();
        for (int no = 1; no <= 3; no++) {
            ProtocolPhase phase = ProtocolPhase.builder().phaseNo(no).phaseName("Phase " + no)
                    .startDate(LocalDate.now().plusDays(no * 3L)).build();
            phase.addItem(ProtocolItem.builder().protocolItemId(no).quantity(2.0).unitPrice(new BigDecimal("100")).build());
            protocol.addPhase(phase);
        }
        when(protocols.findById(7)).thenReturn(Optional.of(protocol));
        when(notes.findByProtocol_ProtocolIdOrderByWrittenAtAsc(7)).thenAnswer(i -> new ArrayList<>(progress));
        when(notes.save(any())).thenAnswer(i -> { progress.add(i.getArgument(0)); return i.getArgument(0); });
        when(invoices.save(any())).thenAnswer(i -> { stored.add(i.getArgument(0)); return i.getArgument(0); });
        when(invoices.findByInvoiceCodeStartingWithAndPaymentStatusNotOrderByInvoiceIdDesc(anyString(), anyString()))
                .thenAnswer(i -> stored.stream().filter(v -> v.getInvoiceCode().startsWith(i.getArgument(0))
                        && !Invoice.CANCELLED.equals(v.getPaymentStatus())).toList());
    }

    @Test
    void onlyCurrentPhaseIssuedAfterStockApprovalAndRetryDoesNotNotifyAgain() {
        protocol.setState("WAITING_STOCK_CHECK");
        assertEquals(0, billing.issuePhaseInvoices(protocol));
        protocol.setState("STOCK_AVAILABLE");
        assertEquals(1, billing.issuePhaseInvoices(protocol));
        assertEquals("GD-000007-01", stored.get(0).getInvoiceCode());
        assertEquals(0, billing.issuePhaseInvoices(protocol));
        assertEquals(1, stored.size());
        verify(notifier, times(1)).notify(any(), anyString(), anyString());
    }

    @Test
    void clinicalCompletionOpensNextPhaseWithoutChangingItsDeadline() {
        billing.issuePhaseInvoices(protocol);
        stored.get(0).setPaymentStatus(Invoice.PAID);
        progress.add(ProtocolProgressNote.builder().content("Hoàn thành giai đoạn 1").build());
        assertEquals(1, billing.issuePhaseInvoices(protocol));
        assertEquals(protocol.getPhases().get(1).getStartDate(), stored.get(1).getDueDate());
        assertEquals("WAITING_PAYMENT", billing.paymentGate(protocol, stored.get(1).getDueDate()));
        assertEquals("MEDICAL_FREEZE", billing.paymentGate(protocol, stored.get(1).getDueDate().plusDays(1)));
    }

    @Test
    void lateIssuanceKeepsOriginalStartDeadline() {
        protocol.getPhases().get(0).setStartDate(LocalDate.now().minusDays(3));
        billing.issuePhaseInvoices(protocol);
        assertEquals(LocalDate.now().minusDays(3), stored.get(0).getDueDate());
    }

    @Test
    void preissuedLegacyFutureInvoiceNotifiesOnceWhenClinicallyAvailable() {
        stored.add(invoice(1, Invoice.PAID));
        stored.add(invoice(2, Invoice.UNPAID));
        billing.issuePhaseInvoices(protocol);
        verifyNoInteractions(notifier);
        progress.add(ProtocolProgressNote.builder().content("Hoàn thành giai đoạn 1").build());
        assertEquals(0, billing.issuePhaseInvoices(protocol));
        billing.issuePhaseInvoices(protocol);
        verify(notifier, times(1)).notify(any(), anyString(), anyString());
    }

    @Test
    void futureLegacyDebtDoesNotBlockCurrentPaidStageButStillPreventsClearance() {
        stored.add(invoice(1, Invoice.PAID));
        stored.add(invoice(2, Invoice.UNPAID));
        assertEquals("CLEAR", billing.paymentGate(protocol, LocalDate.now().plusMonths(1)));
        assertTrue(billing.hasOutstandingBalance(protocol));
        assertThrows(IllegalArgumentException.class, () -> billing.assertPhaseOrder(stored.get(1)));
    }

    @Test
    void emergencyCanTreatButOwesSupplementAndMustFinishPreviousPhaseBeforePayingNext() {
        protocol.getHorse().setHealthStatus("EMERGENCY");
        billing.issuePhaseInvoices(protocol);
        assertEquals(1, stored.size());
        assertEquals("EMERGENCY", billing.paymentGate(protocol, LocalDate.now().plusMonths(1)));
        assertTrue(billing.hasOutstandingBalance(protocol));
        assertTrue(billing.isPhaseSettled(protocol, 1));
        stored.get(0).setPaymentStatus(Invoice.PAID);
        Invoice supplement = invoice(1, Invoice.UNPAID);
        supplement.setInvoiceCode(supplement.getInvoiceCode() + "-BS1");
        stored.add(supplement);
        assertTrue(billing.hasOutstandingBalance(protocol));
        assertThrows(IllegalArgumentException.class, () -> billing.assertPhaseOrder(invoice(2, Invoice.UNPAID)));
    }

    @Test
    void verifiedPaidCallbackPublishesRecoveryEventButUnpaidCallbackDoesNot() {
        Invoice invoice = invoice(1, Invoice.UNPAID);
        billing.onInvoicePaid(invoice);
        verifyNoInteractions(events);
        invoice.setPaymentStatus(Invoice.PAID);
        billing.onInvoicePaid(invoice);
        verify(events).publishEvent(new ProtocolPaymentSettledEvent(7));
        assertEquals("STOCK_AVAILABLE", protocol.getState());
    }

    @Test
    void dispensingRequiresPaymentAndClinicalOrderEvenForEmergency() {
        billing.issuePhaseInvoices(protocol);
        assertThrows(IllegalArgumentException.class, () -> billing.assertCanStartPhase(protocol, 1));
        stored.get(0).setPaymentStatus(Invoice.PAID);
        assertDoesNotThrow(() -> billing.assertCanStartPhase(protocol, 1));
        protocol.getHorse().setHealthStatus("EMERGENCY");
        assertThrows(IllegalArgumentException.class, () -> billing.assertCanStartPhase(protocol, 2));
        stored.get(0).setPaymentStatus(Invoice.UNPAID);
        assertDoesNotThrow(() -> billing.assertCanStartPhase(protocol, 1));
    }

    @Test
    void partialSupplementRemainsDebtButCancelledAndRefundedRecordsDoNot() {
        Invoice supplement = invoice(1, Invoice.PARTIALLY_PAID);
        supplement.setInvoiceCode(supplement.getInvoiceCode() + "-BS1");
        stored.add(supplement);
        assertTrue(billing.hasOutstandingBalance(protocol));
        supplement.setPaymentStatus(Invoice.CANCELLED);
        assertFalse(billing.hasOutstandingBalance(protocol));
        supplement.setPaymentStatus(Invoice.REFUNDED);
        assertFalse(billing.hasOutstandingBalance(protocol));
    }

    private Invoice invoice(int no, String status) {
        return Invoice.builder().invoiceCode(ProtocolPhaseBilling.baseCode(7, no)).paymentStatus(status)
                .dueDate(protocol.getPhases().get(no - 1).getStartDate()).finalPayableAmount(new BigDecimal("200")).build();
    }
}
