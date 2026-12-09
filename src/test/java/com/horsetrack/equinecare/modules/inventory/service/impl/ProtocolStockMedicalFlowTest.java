package com.horsetrack.equinecare.modules.inventory.service.impl;

import com.horsetrack.equinecare.modules.inventory.dto.StockCheckRequestDTO;
import com.horsetrack.equinecare.modules.inventory.entity.*;
import com.horsetrack.equinecare.modules.inventory.repository.*;
import com.horsetrack.equinecare.modules.inventory.service.*;
import com.horsetrack.equinecare.modules.medical.entity.*;
import com.horsetrack.equinecare.modules.medical.repository.*;
import com.horsetrack.equinecare.modules.medical.service.TreatmentProtocolMapper;
import com.horsetrack.equinecare.modules.finance.service.ProtocolPhaseBilling;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.time.LocalDate;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProtocolStockMedicalFlowTest {
    private final TreatmentProtocolRepository protocols = mock(TreatmentProtocolRepository.class);
    private final StockHoldRepository holds = mock(StockHoldRepository.class);
    private final PurchaseOrderRepository orders = mock(PurchaseOrderRepository.class);
    private final StockLedgerService ledger = mock(StockLedgerService.class);
    private final ProtocolPhaseBilling billing = mock(ProtocolPhaseBilling.class);
    private final ProtocolProgressNoteRepository notes = mock(ProtocolProgressNoteRepository.class);
    private final AppNotificationService notifications = mock(AppNotificationService.class);
    private final ProtocolStockServiceImpl service = new ProtocolStockServiceImpl(protocols, holds, orders,
            ledger, mock(TreatmentProtocolMapper.class), notes, billing,
            mock(DispensingHistory.class), notifications);
    private final InventoryItem item = InventoryItem.builder().itemId(4).itemName("Medicine").build();

    private TreatmentProtocol protocol(double available) {
        TreatmentProtocol protocol = TreatmentProtocol.builder().protocolId(8).state("WAITING_STOCK_CHECK")
                .requiredBy(LocalDate.now().plusDays(10)).build();
        for (int n = 1; n <= 2; n++) {
            ProtocolPhase phase = ProtocolPhase.builder().phaseNo(n).startDate(LocalDate.now().plusDays(n)).build();
            phase.addItem(ProtocolItem.builder().item(item).quantity(3d).build());
            protocol.addPhase(phase);
        }
        when(protocols.findById(8)).thenReturn(Optional.of(protocol));
        when(protocols.findByIdForUpdate(8)).thenReturn(Optional.of(protocol));
        when(ledger.availableLocked(4)).thenReturn(available);
        return protocol;
    }

    private StockCheckRequestDTO incoming(LocalDate eta, double ordered, double received) {
        PurchaseOrder order = PurchaseOrder.builder().orderId(9).purpose("PROTOCOL").protocolId(8)
                .status("PARTIALLY_RECEIVED").expectedDeliveryDate(eta).build();
        order.addLine(PurchaseOrderLine.builder().item(item).quantityOrdered(ordered).quantityReceived(received).build());
        when(orders.findByIdForUpdate(9)).thenReturn(Optional.of(order));
        return new StockCheckRequestDTO(List.of(new StockCheckRequestDTO.Shortage(4, LocalDate.now(), 9)), null);
    }

    @Test void allPhasesAreReservedAndApprovedWithoutExtraVetConfirmation() {
        var protocol = protocol(6);
        service.checkStock(8, null);
        verify(ledger).hold(eq(4), eq(6d), eq("PROTOCOL"), eq(8), anyString());
        assertThat(protocol.getState()).isEqualTo("STOCK_AVAILABLE");
        assertThat(protocol.getConfirmedAt()).isNotNull();
        verify(billing).issuePhaseInvoices(protocol);
    }

    @Test void timelyRemainingIncomingApprovesPlanButDoesNotCreatePhysicalStock() {
        var protocol = protocol(2);
        service.checkStock(8, incoming(LocalDate.now().plusDays(1), 7, 3));
        assertThat(protocol.getState()).isEqualTo("STOCK_AVAILABLE");
        ArgumentCaptor<StockHold> saved = ArgumentCaptor.forClass(StockHold.class);
        verify(holds).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo("SHORT");
        assertThat(saved.getValue().getQtyHeld()).isEqualTo(2);
        verify(ledger).hold(eq(4), eq(2d), anyString(), eq(8), anyString());
        verify(billing).issuePhaseInvoices(protocol);
    }

    @Test void lateOrderCannotUseClientEtaOrLaterRequiredByToApprove() {
        var protocol = protocol(2);
        service.checkStock(8, incoming(LocalDate.now().plusDays(2), 10, 0));
        assertThat(protocol.getState()).isEqualTo("REQUIRES_VET_REVIEW");
        assertThat(protocol.getIsDelayed()).isTrue();
        verify(billing, never()).issuePhaseInvoices(any());
        verify(notifications).push(eq(protocol.getVet()), eq("PROTOCOL_STOCK"), anyString(), contains("đổi"));
    }

    @Test void alreadyReceivedQuantityCannotSatisfyMissingStockAgain() {
        var protocol = protocol(2);
        service.checkStock(8, incoming(LocalDate.now().plusDays(1), 7, 4));
        assertThat(protocol.getState()).isEqualTo("REQUIRES_VET_REVIEW");
        verify(billing, never()).issuePhaseInvoices(any());
    }

    @Test void shortageWithoutVerifiedOrderCannotApprove() {
        var protocol = protocol(2);
        service.checkStock(8, new StockCheckRequestDTO(List.of(new StockCheckRequestDTO.Shortage(4, LocalDate.now(), null)), null));
        assertThat(protocol.getState()).isEqualTo("REQUIRES_VET_REVIEW");
        verify(billing, never()).issuePhaseInvoices(any());
    }

    @Test void incomingCommittedToAnotherProtocolCannotBePromisedAgain() {
        var protocol = protocol(2);
        var request = incoming(LocalDate.now().plusDays(1), 7, 3);
        when(holds.findByPurchaseOrderIdAndStatus(9, "SHORT")).thenReturn(List.of(
                StockHold.builder().protocolId(10).item(item).qtyNeeded(2d).qtyHeld(0d).build()));
        service.checkStock(8, request);
        assertThat(protocol.getState()).isEqualTo("REQUIRES_VET_REVIEW");
    }

    @Test void approvedIncomingCannotBeDispensedBeforeReceipt() {
        var protocol = protocol(2);
        protocol.setState("STOCK_AVAILABLE");
        when(holds.findByProtocolIdAndStatusIn(eq(8), any())).thenReturn(List.of(
                StockHold.builder().protocolId(8).item(item).status("SHORT").qtyNeeded(6d).qtyHeld(2d).build()));
        assertThatIllegalArgumentException().isThrownBy(() -> service.dispense(8, List.of(1)))
                .withMessageContaining("chưa được giữ đủ");
        verify(ledger, never()).issueHeldFefo(anyInt(), anyDouble(), anyString(), anyInt(), anyString());
    }

    @Test void receiptFillsOnlyOutstandingHoldsWithoutRecreatingDispensedPhases() {
        var protocol = protocol(4);
        protocol.setState("IN_TREATMENT");
        var hold = StockHold.builder().protocolId(8).item(item).status("SHORT").qtyNeeded(5d).qtyHeld(1d).qtyAvailable(1d).build();
        when(holds.findByProtocolIdAndStatusIn(8, List.of("SHORT"))).thenReturn(List.of(hold));
        service.recheckAfterReceipt(8);
        assertThat(hold.getQtyHeld()).isEqualTo(5);
        assertThat(hold.getStatus()).isEqualTo("HELD");
        assertThat(protocol.getState()).isEqualTo("IN_TREATMENT");
        verify(ledger, never()).release(anyInt(), anyDouble(), anyString(), anyInt(), anyString());
        verify(billing, never()).issuePhaseInvoices(any());
    }

    @Test void supplementEndpointCannotIssueFuturePhaseReservations() {
        var protocol = protocol(6);
        protocol.setState("IN_TREATMENT");
        when(billing.dispensedPhases(protocol)).thenReturn(Set.of(1));
        when(holds.findByProtocolIdAndStatusIn(8, List.of("HELD", "SHORT"))).thenReturn(List.of(
                StockHold.builder().holdId(20).protocolId(8).item(item).status("HELD").qtyNeeded(3d).qtyHeld(3d).build()));
        assertThatIllegalArgumentException().isThrownBy(() -> service.dispense(8, null))
                .withMessageContaining("không có thuốc bổ sung");
        verify(ledger, never()).issueHeldFefo(anyInt(), anyDouble(), anyString(), anyInt(), anyString());
    }

    @Test void paymentOrPhaseOrderRejectionOccursBeforePhysicalIssue() {
        var protocol = protocol(6);
        protocol.setState("STOCK_AVAILABLE");
        doThrow(new IllegalArgumentException("Payment required")).when(billing).assertCanStartPhase(protocol, 1);
        assertThatIllegalArgumentException().isThrownBy(() -> service.dispense(8, List.of(1)))
                .withMessageContaining("Payment required");
        verify(ledger, never()).issueHeldFefo(anyInt(), anyDouble(), anyString(), anyInt(), anyString());
    }

    @Test void initialDefaultDispenseIssuesOnlyFirstPhaseAndKeepsLaterReservation() {
        var protocol = protocol(6);
        protocol.setState("STOCK_AVAILABLE");
        var hold = StockHold.builder().holdId(20).protocolId(8).item(item).status("HELD")
                .qtyNeeded(6d).qtyHeld(6d).build();
        when(holds.findByProtocolIdAndStatusIn(8, List.of("HELD", "SHORT"))).thenReturn(List.of(hold));
        service.dispense(8, null);
        verify(billing).assertCanStartPhase(protocol, 1);
        verify(billing, never()).assertCanStartPhase(protocol, 2);
        verify(ledger).issueHeldFefo(eq(4), eq(3d), eq("PROTOCOL"), eq(8), anyString());
        assertThat(hold.getQtyHeld()).isEqualTo(3d);
        assertThat(hold.getStatus()).isEqualTo("HELD");
        assertThat(protocol.getState()).isEqualTo("IN_TREATMENT");
    }

    @Test void etaChangeRevokesUnstartedApprovalWithoutTouchingPhysicalHolds() {
        var protocol = protocol(2);
        protocol.setState("STOCK_AVAILABLE");
        incoming(LocalDate.now().plusDays(2), 6, 0);
        when(holds.findByPurchaseOrderIdAndStatus(9, "SHORT")).thenReturn(List.of(
                StockHold.builder().protocolId(8).item(item).status("SHORT").qtyNeeded(6d).qtyHeld(2d).build()));
        service.recheckIncomingOrder(9);
        assertThat(protocol.getState()).isEqualTo("REQUIRES_VET_REVIEW");
        assertThat(protocol.getIsDelayed()).isTrue();
        verifyNoInteractions(ledger);
        verify(notifications).push(eq(protocol.getVet()), eq("PROTOCOL_STOCK"), anyString(), contains("đổi"));
    }

    @Test void cancelledShipmentFlagsOngoingTreatmentWithoutUndoingIssuedStock() {
        var protocol = protocol(2);
        protocol.setState("IN_TREATMENT");
        incoming(LocalDate.now().plusDays(1), 6, 0);
        orders.findByIdForUpdate(9).orElseThrow().setStatus("CANCELLED");
        when(holds.findByPurchaseOrderIdAndStatus(9, "SHORT")).thenReturn(List.of(
                StockHold.builder().protocolId(8).item(item).status("SHORT").qtyNeeded(6d).qtyHeld(2d).build()));
        service.recheckIncomingOrder(9);
        assertThat(protocol.getState()).isEqualTo("IN_TREATMENT");
        assertThat(protocol.getWaitNote()).contains("đổi");
        verifyNoInteractions(ledger);
    }

    @Test void stockAssessmentLocksSelectedAndExistingOrdersInOrderBeforeProtocolAndInventory() {
        protocol(2);
        var request = incoming(LocalDate.now().plusDays(1), 6, 0);
        when(holds.findByProtocolIdAndStatusIn(8, List.of("HELD", "SHORT"))).thenReturn(List.of(
                StockHold.builder().protocolId(8).purchaseOrderId(5).build()));
        service.checkStock(8, request);
        var sequence = inOrder(orders, protocols, ledger);
        sequence.verify(orders).findByIdForUpdate(5);
        sequence.verify(orders).findByIdForUpdate(9);
        sequence.verify(protocols).findByIdForUpdate(8);
        sequence.verify(ledger).availableLocked(4);
    }

    @Test void receiptPreparationLocksAllDirectlyLinkedOrdersBeforeAffectedProtocols() {
        when(holds.findByPurchaseOrderIdAndStatus(9, "SHORT")).thenReturn(List.of(
                StockHold.builder().protocolId(8).build()));
        when(holds.findByProtocolIdAndStatusIn(8, List.of("HELD", "SHORT"))).thenReturn(List.of(
                StockHold.builder().protocolId(8).purchaseOrderId(5).build(),
                StockHold.builder().protocolId(8).purchaseOrderId(9).build()));
        service.prepareReceipt(9);
        var sequence = inOrder(orders, protocols);
        sequence.verify(orders).findByIdForUpdate(5);
        sequence.verify(orders).findByIdForUpdate(9);
        sequence.verify(protocols).findByIdForUpdate(8);
        verifyNoInteractions(ledger);
    }

    @Test void assessmentRetriesChangedLinksRatherThanLockingAnotherOrderAfterProtocol() {
        protocol(6);
        when(holds.findByProtocolIdAndStatusIn(8, List.of("HELD", "SHORT"))).thenReturn(List.of(), List.of(
                StockHold.builder().protocolId(8).purchaseOrderId(5).build()));
        assertThatIllegalStateException().isThrownBy(() -> service.checkStock(8, null))
                .withMessageContaining("thử lại");
        verify(orders, never()).findByIdForUpdate(anyInt());
        verifyNoInteractions(ledger);
    }
}
