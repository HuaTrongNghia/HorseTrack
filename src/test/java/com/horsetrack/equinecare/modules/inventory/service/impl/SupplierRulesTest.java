package com.horsetrack.equinecare.modules.inventory.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.horsetrack.equinecare.modules.inventory.dto.SupplierRequestDTO;
import com.horsetrack.equinecare.modules.inventory.entity.Supplier;
import com.horsetrack.equinecare.modules.inventory.repository.SupplierRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SupplierRulesTest {
    private final ObjectMapper json = new ObjectMapper();
    private final SupplierRepository suppliers = mock(SupplierRepository.class);
    private final SupplierServiceImpl service = new SupplierServiceImpl(suppliers);

    @Test
    void ignoresLegacyEmailInRequestAndDoesNotExposeHistoricalEmail() throws Exception {
        var supplier = Supplier.builder().supplierId(1).contactEmail("old@example.test").build();
        when(suppliers.findById(1)).thenReturn(Optional.of(supplier));
        when(suppliers.save(any())).thenAnswer(call -> call.getArgument(0));
        var request = json.readValue("""
                {"supplierName":"  Công   ty B3W  ","contactEmail":"legacy-client-value"}
                """, SupplierRequestDTO.class);

        var response = service.updateSupplier(1, request);

        verify(suppliers).existsBySupplierNameIgnoreCaseAndSupplierIdNot("Công ty B3W", 1);
        assertThat(supplier.getContactEmail()).isEqualTo("old@example.test");
        assertThat(response.getSupplierName()).isEqualTo("Công ty B3W");
        assertThat(json.valueToTree(response).has("contactEmail")).isFalse();
    }

    @Test
    void rejectsInvalidSupplierNames() {
        var request = SupplierRequestDTO.builder().supplierName("00whdf").build();
        assertThatIllegalArgumentException().isThrownBy(() -> service.createSupplier(request));
        verify(suppliers, never()).save(any());
    }
}
