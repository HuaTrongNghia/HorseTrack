package com.horsetrack.equinecare.modules.inventory.service.impl;

import com.horsetrack.equinecare.modules.inventory.dto.*;
import com.horsetrack.equinecare.modules.inventory.entity.*;
import com.horsetrack.equinecare.modules.inventory.repository.*;
import com.horsetrack.equinecare.modules.inventory.service.StockLedgerService;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PurchaseOrderDatesTest {
    private final PurchaseOrderRepository orders = mock(PurchaseOrderRepository.class);
    private final SupplierRepository suppliers = mock(SupplierRepository.class);
    private final InventoryItemRepository items = mock(InventoryItemRepository.class);
    private final StockLedgerService ledger = mock(StockLedgerService.class);
    private final PurchaseOrderServiceImpl service = new PurchaseOrderServiceImpl(
            orders, suppliers, items, null, ledger, null, mock(StockHoldRepository.class), mock(EntityManager.class), mock(com.horsetrack.equinecare.modules.inventory.service.ProtocolStockService.class));
    private final InventoryItem item = InventoryItem.builder().itemId(4).itemName("Thuốc").unitPrice(BigDecimal.TEN).build();
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private PurchaseOrderCreateRequestDTO creation(LocalDate suppliedEta) {
        when(suppliers.findById(2)).thenReturn(Optional.of(Supplier.builder().supplierId(2).isActive(true).build()));
        when(items.findById(4)).thenReturn(Optional.of(item));
        when(orders.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        return PurchaseOrderCreateRequestDTO.builder().supplierId(2).purpose("RESTOCK")
                .expectedDeliveryDate(suppliedEta)
                .lines(List.of(new PurchaseOrderCreateRequestDTO.Line(4, 10.0, null))).build();
    }

    @Test
    void creationNeedsNoClientDateAndCalculatesThreeCalendarDays() {
        var request = creation(null);
        try (var validator = Validation.buildDefaultValidatorFactory()) {
            assertThat(validator.getValidator().validate(request)).isEmpty();
        }
        var result = service.createOrder(request);
        assertThat(result.getExpectedDeliveryDate()).isEqualTo(result.getOrderedAt().toLocalDate().plusDays(3));
        verify(ledger, never()).receive(anyInt(), anyDouble(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void legacyClientDateCannotOverrideCalculatedEta() {
        var result = service.createOrder(creation(LocalDate.of(2000, 1, 1)));
        assertThat(result.getExpectedDeliveryDate()).isEqualTo(result.getOrderedAt().toLocalDate().plusDays(3));
    }

    private PurchaseOrder receivingOrder() {
        PurchaseOrder order = PurchaseOrder.builder().orderId(8).status("ORDERED").purpose("RESTOCK")
                .orderedAt(LocalDateTime.now(VN)).expectedDeliveryDate(LocalDate.now(VN).plusDays(3)).build();
        order.addLine(PurchaseOrderLine.builder().poLineId(11).item(item).quantityOrdered(10.0)
                .quantityReceived(0.0).unitPrice(BigDecimal.TEN).build());
        when(orders.findByIdForUpdate(8)).thenReturn(Optional.of(order));
        when(ledger.receive(anyInt(), anyDouble(), any(), any(), any(), any(), any(), any()))
                .thenReturn(StockTransaction.builder().build());
        return order;
    }

    private PurchaseOrderReceiveRequestDTO receipt(double quantity) {
        return new PurchaseOrderReceiveRequestDTO(
                List.of(new PurchaseOrderReceiveRequestDTO.Line(11, quantity, null, null)), null);
    }

    @Test
    void fullReceiptChangesEtaToActualDayAndPreservesPreviousEta() {
        var order = receivingOrder();
        LocalDate planned = order.getExpectedDeliveryDate();
        var result = service.receiveOrder(8, receipt(10));
        assertThat(result.getStatus()).isEqualTo("RECEIVED");
        assertThat(result.getExpectedDeliveryDate()).isEqualTo(result.getReceivedAt().toLocalDate());
        assertThat(result.getPreviousEta()).isEqualTo(planned);
        assertThatIllegalArgumentException().isThrownBy(() -> service.receiveOrder(8, receipt(10)));
        verify(ledger, times(1)).receive(anyInt(), anyDouble(), any(), any(), any(), any(), any(), any());
        verify(orders, never()).findById(8);
    }

    @Test
    void partialReceiptAlsoUpdatesEtaToReceiptDay() {
        receivingOrder();
        var result = service.receiveOrder(8, receipt(3));
        assertThat(result.getStatus()).isEqualTo("PARTIALLY_RECEIVED");
        assertThat(result.getExpectedDeliveryDate()).isEqualTo(LocalDate.now(VN));
        assertThat(result.getReceivedAt()).isNull();
        assertThat(result.getLines().getFirst().getQuantityRemaining()).isEqualTo(7.0);
    }

    @Test
    void invalidReceiptDoesNotChangeEtaOrStock() {
        var order = receivingOrder();
        LocalDate original = order.getExpectedDeliveryDate();
        assertThatIllegalArgumentException().isThrownBy(() -> service.receiveOrder(8, receipt(11)));
        assertThat(order.getExpectedDeliveryDate()).isEqualTo(original);
        verify(ledger, never()).receive(anyInt(), anyDouble(), any(), any(), any(), any(), any(), any());
    }
}
