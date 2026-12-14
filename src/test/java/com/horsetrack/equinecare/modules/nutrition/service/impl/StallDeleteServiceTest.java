package com.horsetrack.equinecare.modules.nutrition.service.impl;

import com.horsetrack.equinecare.common.exception.ConflictException;
import com.horsetrack.equinecare.common.exception.ResourceNotFoundException;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.care.repository.CareTaskRepository;
import com.horsetrack.equinecare.modules.horse.entity.Stall;
import com.horsetrack.equinecare.modules.horse.repository.StallRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class StallDeleteServiceTest {
    private final StallRepository stalls = mock(StallRepository.class);
    private final CareTaskRepository tasks = mock(CareTaskRepository.class);
    private final AuditTrail audit = mock(AuditTrail.class);
    private final StallServiceImpl service = new StallServiceImpl(stalls, null, null, audit, tasks, null);
    private final Stall stall = Stall.builder().stallId(9).stallCode("B-03").barnZone("B").build();

    @ParameterizedTest
    @ValueSource(strings = {"9", "B-03"})
    void archivesEmptyStallAndKeepsTaskHistory(String ref) {
        when(stalls.findActiveIdByCode("B-03")).thenReturn(Optional.of(9));
        when(stalls.findByIdForUpdate(9)).thenReturn(Optional.of(stall));
        service.deleteStall(ref);
        assertThat(stall.getDeletedAt()).isNotNull();
        verify(stalls).save(stall);
        verify(stalls, never()).delete(any(Stall.class));
        verify(audit).record(eq("DELETE_STALL"), eq("Stalls"), contains("B-03"), anyString());
    }

    @Test
    void occupiedStallCannotBeDeleted() {
        when(stalls.findByIdForUpdate(9)).thenReturn(Optional.of(stall));
        when(stalls.existsByIdAndHorseIsNotNull(9)).thenReturn(true);
        assertThatThrownBy(() -> service.deleteStall("9")).isInstanceOf(ConflictException.class);
        assertThat(stall.getDeletedAt()).isNull();
        verifyNoInteractions(audit);
    }

    @Test
    void pendingTasksBlockDeletionEvenWithoutHorse() {
        when(stalls.findByIdForUpdate(9)).thenReturn(Optional.of(stall));
        when(tasks.existsByStall_StallIdAndStatusIn(9, List.of("TODO", "IN_PROGRESS"))).thenReturn(true);
        assertThatThrownBy(() -> service.deleteStall("9")).isInstanceOf(ConflictException.class);
        assertThat(stall.getDeletedAt()).isNull();
        verifyNoInteractions(audit);
    }

    @Test
    void missingOrArchivedStallCannotBeDeletedAgain() {
        assertThatThrownBy(() -> service.deleteStall("9")).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(tasks, audit);
    }
}
