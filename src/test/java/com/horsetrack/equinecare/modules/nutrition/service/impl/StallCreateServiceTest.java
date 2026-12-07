package com.horsetrack.equinecare.modules.nutrition.service.impl;

import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.horse.entity.Stall;
import com.horsetrack.equinecare.modules.horse.repository.StallRepository;
import com.horsetrack.equinecare.modules.nutrition.dto.StallCreateRequestDTO;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class StallCreateServiceTest {
    private final StallRepository stalls = mock(StallRepository.class);
    private final AuditTrail audit = mock(AuditTrail.class);
    private final StallServiceImpl service = new StallServiceImpl(stalls, null, null, audit, null, null);

    @Test
    void createsEmptyCleanStallAndPreservesExistingZoneSpelling() {
        when(stalls.findDistinctBarnZones()).thenReturn(List.of("Khu A"));
        when(stalls.saveAndFlush(any())).thenAnswer(invocation -> {
            Stall stall = invocation.getArgument(0);
            stall.setStallId(99);
            return stall;
        });
        var result = service.createStall(new StallCreateRequestDTO(" a-05 ", " khu a ", new BigDecimal("1000000")));
        assertThat(result.getStallId()).isEqualTo(99);
        assertThat(result.getStallCode()).isEqualTo("A-05");
        assertThat(result.getBarnZone()).isEqualTo("Khu A");
        assertThat(result.getCleanStatus()).isEqualTo("CLEAN");
        assertThat(result.getCurrentHorseId()).isNull();
        assertThat(result.getCapacity()).isEqualTo(1);
        assertThat(result.getMonthlyBaseFee()).isEqualByComparingTo("1000000");
        verify(audit).record(eq("CREATE_STALL"), eq("Stalls"), isNull(), contains("stallId=99"));
    }

    @Test
    void matchesExistingVietnameseZoneAcrossUnicodeRepresentations() {
        when(stalls.findDistinctBarnZones()).thenReturn(List.of("Khu Á"));
        when(stalls.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var result = service.createStall(new StallCreateRequestDTO("A-06", "khu a\u0301", null));
        assertThat(result.getBarnZone()).isEqualTo("Khu Á");
    }

    @Test
    void allowsNewZoneAndDefaultsFeeToZero() {
        when(stalls.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var result = service.createStall(new StallCreateRequestDTO("B-01", "B", null));
        assertThat(result.getBarnZone()).isEqualTo("B");
        assertThat(result.getMonthlyBaseFee()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void rejectsExistingCodeBeforeSaving() {
        when(stalls.existsByNormalizedCode("A-05")).thenReturn(true);
        assertThatIllegalArgumentException().isThrownBy(() -> service.createStall(new StallCreateRequestDTO("a-05", "A", null)))
                .withMessageContaining("đã tồn tại");
        verify(stalls, never()).saveAndFlush(any());
        verifyNoInteractions(audit);
    }

    @Test
    void reportsDuplicateCodeForConcurrentSqlServerInsert() {
        when(stalls.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate",
                new SQLException("unique constraint", "23000", 2627)));
        assertThatIllegalArgumentException().isThrownBy(() -> service.createStall(new StallCreateRequestDTO("A-05", "A", null)))
                .withMessageContaining("đã tồn tại");
        verifyNoInteractions(audit);
    }

    @Test
    void doesNotMaskUnrelatedDatabaseErrorsAsDuplicates() {
        var failure = new DataIntegrityViolationException("other failure", new SQLException("check", "23000", 547));
        when(stalls.saveAndFlush(any())).thenThrow(failure);
        assertThatThrownBy(() -> service.createStall(new StallCreateRequestDTO("A-05", "A", null))).isSameAs(failure);
    }
}
