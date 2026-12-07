package com.horsetrack.equinecare.modules.care.service.impl;

import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.care.entity.CareTask;
import com.horsetrack.equinecare.modules.care.repository.CareTaskRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.nutrition.service.NutritionScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class CareTaskHandoverTest {

    private final UserRepository users = mock(UserRepository.class);
    private final HorseRepository horses = mock(HorseRepository.class);
    private final CareTaskRepository tasks = mock(CareTaskRepository.class);
    private final NutritionScope nutritionScope = mock(NutritionScope.class);
    private final CareTaskServiceImpl service = new CareTaskServiceImpl(tasks, null, null, users, horses, null,
            null, null, null, null, null, null, null, nutritionScope);
    private final User groom = User.builder().userId(1).roleName("Groom").build();
    private final User recipient = User.builder().userId(2).roleName("Groom").build();
    private final Horse horse = Horse.builder().horseId(20).build();

    @BeforeEach
    void authenticateGroom() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("groom", null, List.of()));
        when(users.findByUsername("groom")).thenReturn(Optional.of(groom));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void cleaningCannotCompleteWhileGroomIsTrainingEvenWithoutAHorseInStall() {
        var guard = mock(com.horsetrack.equinecare.modules.care.service.HorseScheduleGuard.class);
        var cleaningService = new CareTaskServiceImpl(tasks, null, null, users, horses, null,
                null, null, null, null, null, guard, null, nutritionScope);
        when(tasks.findByIdForUpdate(8)).thenReturn(Optional.of(
                CareTask.builder().taskId(8).groom(groom).taskType("CLEAN").status("TODO").build()));
        doThrow(new IllegalArgumentException("Đang thực hiện phiên tập"))
                .when(guard).assertGroomCanClean(1);

        assertThatThrownBy(() -> cleaningService.completeTask(8))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("phiên tập");
        verify(tasks, never()).save(any());
    }

    @Test
    void checksFreshAssignmentAfterLockingHorse() {
        when(tasks.findHorseIdByTaskId(8)).thenReturn(Optional.of(20));
        when(horses.findByIdForUpdate(20)).thenReturn(Optional.of(horse));
        when(tasks.findByIdForUpdate(8)).thenReturn(Optional.of(
                CareTask.builder().taskId(8).horse(horse).groom(recipient).status("TODO").build()));

        assertThatThrownBy(() -> service.completeTask(8)).isInstanceOf(AccessDeniedException.class);

        var ordered = inOrder(tasks, horses);
        ordered.verify(tasks).findHorseIdByTaskId(8);
        ordered.verify(horses).findByIdForUpdate(20);
        ordered.verify(tasks).findByIdForUpdate(8);
        verify(tasks, never()).save(any());
    }

    @Test
    void currentZoneGroomCanReadPreviouslyAssignedHistoryButCannotCompleteIt() {
        when(horses.findById(20)).thenReturn(Optional.of(horse));
        when(tasks.findHistory(20, PageRequest.of(0, 20))).thenReturn(new PageImpl<>(List.of(
                CareTask.builder().taskId(8).horse(horse).groom(recipient).status("DONE").instructions("Dose").build())));

        var history = service.getHorseHistory(20, 0, 20);

        verify(nutritionScope).checkGroomZone(groom, horse);
        assertThat(history.getContent()).singleElement().satisfies(task -> {
            assertThat(task.getGroomId()).isEqualTo(2);
            assertThat(task.getInstructions()).isEqualTo("Dose");
            assertThat(task.getCanComplete()).isFalse();
        });
    }

    @Test
    void formerZoneGroomCannotReadHorseHistory() {
        when(horses.findById(20)).thenReturn(Optional.of(horse));
        doThrow(new AccessDeniedException("outside zone")).when(nutritionScope).checkGroomZone(groom, horse);

        assertThatThrownBy(() -> service.getHorseHistory(20, 0, 20)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(tasks);
    }
}
