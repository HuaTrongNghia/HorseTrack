package com.horsetrack.equinecare.modules.nutrition.service.impl;

import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.GroomProfile;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.GroomProfileRepository;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.care.entity.CareTask;
import com.horsetrack.equinecare.modules.care.repository.CareTaskRepository;
import com.horsetrack.equinecare.modules.horse.entity.Stall;
import com.horsetrack.equinecare.modules.horse.repository.StallRepository;
import com.horsetrack.equinecare.modules.nutrition.dto.StallCleanStatusDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class StallCleaningStatusTest {
    private final StallRepository stalls = mock(StallRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final GroomProfileRepository grooms = mock(GroomProfileRepository.class);
    private final CareTaskRepository tasks = mock(CareTaskRepository.class);
    private final com.horsetrack.equinecare.modules.care.service.HorseScheduleGuard guard = mock(com.horsetrack.equinecare.modules.care.service.HorseScheduleGuard.class);
    private final StallServiceImpl service = new StallServiceImpl(stalls, users, grooms, mock(AuditTrail.class), tasks, guard);
    private final Stall stall = Stall.builder().stallId(9).stallCode("A-9").barnZone("A").cleanStatus("NEEDS_CLEANING").build();

    @AfterEach
    void cleanup() { SecurityContextHolder.clearContext(); }

    @Test
    void rejectsClientMarkingCleanWhileAssignedTaskIsOpen() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("groom", null, List.of()));
        when(users.findByUsername("groom")).thenReturn(Optional.of(User.builder().userId(12).roleName("Groom").build()));
        when(grooms.findById(12)).thenReturn(Optional.of(GroomProfile.builder().assignedBarnZone("A").build()));
        when(stalls.findByIdForUpdate(9)).thenReturn(Optional.of(stall));
        when(tasks.findOpenStallCleaningForUpdate(9)).thenReturn(List.of(CareTask.builder().status("TODO").build()));
        StallCleanStatusDTO request = new StallCleanStatusDTO();
        request.setStatus("CLEAN");
        assertThatIllegalArgumentException().isThrownBy(() -> service.updateCleanStatus(9, request))
                .withMessageContaining("Việc hôm nay");
        assertThat(stall.getCleanStatus()).isEqualTo("NEEDS_CLEANING");
        verify(stalls, never()).save(any());
    }

    @Test
    void repeatedCleanUpdateAfterCompletingTaskSucceedsWithoutAnotherWrite() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("groom", null, List.of()));
        when(users.findByUsername("groom")).thenReturn(Optional.of(User.builder().userId(12).roleName("Groom").build()));
        when(grooms.findById(12)).thenReturn(Optional.of(GroomProfile.builder().assignedBarnZone("A").build()));
        when(stalls.findByIdForUpdate(9)).thenReturn(Optional.of(stall));
        stall.setCleanStatus("CLEAN");
        StallCleanStatusDTO request = new StallCleanStatusDTO();
        request.setStatus("CLEAN");
        var result = service.updateCleanStatus(9, request);
        assertThat(result.getCleanStatus()).isEqualTo("CLEAN");
        verify(stalls, never()).save(any());
    }

    @Test
    void activeTrainingBlocksDirectStallCleaningConfirmation() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("groom", null, List.of()));
        when(users.findByUsername("groom")).thenReturn(Optional.of(User.builder().userId(12).roleName("Groom").build()));
        when(grooms.findById(12)).thenReturn(Optional.of(GroomProfile.builder().assignedBarnZone("A").build()));
        when(stalls.findByIdForUpdate(9)).thenReturn(Optional.of(stall));
        doThrow(new IllegalArgumentException("Đang thực hiện phiên tập")).when(guard).assertGroomCanClean(12);
        StallCleanStatusDTO request = new StallCleanStatusDTO();
        request.setStatus("CLEAN");
        assertThatIllegalArgumentException().isThrownBy(() -> service.updateCleanStatus(9, request));
        assertThat(stall.getCleanStatus()).isEqualTo("NEEDS_CLEANING");
        verify(stalls, never()).save(any());
    }

    @Test
    void completedTaskMarksTheStallClean() {
        when(stalls.findByIdForUpdate(9)).thenReturn(Optional.of(stall));
        service.markCleanedByTask(stall, "việc #55");
        assertThat(stall.getCleanStatus()).isEqualTo("CLEAN");
        verify(stalls).save(stall);
    }
}
