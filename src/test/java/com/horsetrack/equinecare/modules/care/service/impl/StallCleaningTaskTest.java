package com.horsetrack.equinecare.modules.care.service.impl;

import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.care.dto.CareTaskCreateRequestDTO;
import com.horsetrack.equinecare.modules.care.entity.CareTask;
import com.horsetrack.equinecare.modules.care.repository.CareTaskRepository;
import com.horsetrack.equinecare.modules.care.service.HorseScheduleGuard;
import com.horsetrack.equinecare.modules.horse.entity.Stall;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.nutrition.service.NutritionFeedTaskService;
import com.horsetrack.equinecare.modules.nutrition.service.StallService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class StallCleaningTaskTest {
    private final CareTaskRepository tasks = mock(CareTaskRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final HorseRepository horses = mock(HorseRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private final NutritionFeedTaskService feed = mock(NutritionFeedTaskService.class);
    private final HorseScheduleGuard schedule = mock(HorseScheduleGuard.class);
    private final StallService stalls = mock(StallService.class);
    private final AppNotificationService notifications = mock(AppNotificationService.class);
    private final CareTaskServiceImpl service = new CareTaskServiceImpl(tasks, null, null, users, horses, em,
            null, null, feed, notifications, mock(AuditTrail.class), schedule, stalls, null);
    private final User groom = User.builder().userId(12).roleName("Groom").build();
    private final Stall stall = Stall.builder().stallId(9).stallCode("A-9").cleanStatus("NEEDS_CLEANING").build();
    private final CareTask cleaning = CareTask.builder().taskId(55).taskType("CLEAN").groom(groom).stall(stall)
            .status("TODO").taskDate(LocalDate.now()).scheduledTime(LocalTime.MIDNIGHT).build();

    @BeforeEach
    void setup() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("groom", null, List.of()));
        when(users.findByUsername("groom")).thenReturn(Optional.of(groom));
        when(tasks.findByIdForUpdate(55)).thenReturn(Optional.of(cleaning));
        when(tasks.findStallIdByTaskId(55)).thenReturn(Optional.of(9));
        when(em.find(Stall.class, 9, LockModeType.PESSIMISTIC_WRITE)).thenReturn(stall);
    }

    @AfterEach
    void cleanup() { SecurityContextHolder.clearContext(); }

    @Test
    void completesEmptyStallAfterCheckingGroomTraining() {
        service.completeTask(55);
        assertThat(cleaning.getStatus()).isEqualTo("DONE");
        assertThat(cleaning.getCompletedAt()).isNotNull();
        verify(stalls).markCleanedByTask(eq(stall), anyString());
        var ordered = inOrder(em, tasks);
        ordered.verify(em).find(Stall.class, 9, LockModeType.PESSIMISTIC_WRITE);
        ordered.verify(tasks).findByIdForUpdate(55);
        verify(schedule).assertGroomCanClean(groom.getUserId());
        verifyNoInteractions(horses, notifications);
    }

    @Test
    void oldOrOtherGroomCannotCompleteCleaning() {
        cleaning.setGroom(User.builder().userId(99).build());
        assertThatThrownBy(() -> service.completeTask(55)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(tasks, never()).save(any());
        verifyNoInteractions(stalls);
    }

    @Test
    void rejectsManualCleaningBeforeHorseLookup() {
        assertThatIllegalArgumentException().isThrownBy(() -> service.createTask(
                CareTaskCreateRequestDTO.builder().taskType("CLEAN").horseId(21).build()))
                .withMessageContaining("tự động");
        verifyNoInteractions(horses, tasks);
    }

    @Test
    void emptyStallTaskIsVisibleInTodaysTasks() {
        when(tasks.findByGroom_UserIdAndTaskDateOrderByScheduledTimeAsc(12, LocalDate.now())).thenReturn(List.of(cleaning));
        assertThat(service.getMyTasksToday()).singleElement().satisfies(task -> {
            assertThat(task.getHorseId()).isNull();
            assertThat(task.getStallCode()).isEqualTo("A-9");
            assertThat(task.getCanComplete()).isTrue();
        });
    }

    @Test
    void unfinishedCleaningFromYesterdayRemainsVisibleToday() {
        cleaning.setTaskDate(LocalDate.now().minusDays(1));
        when(tasks.findUnfinishedStallCleaningBefore(12, LocalDate.now())).thenReturn(List.of(cleaning));
        assertThat(service.getMyTasksToday()).singleElement().satisfies(task -> assertThat(task.getTaskId()).isEqualTo(55));
    }

    @Test
    void cannotCompleteSameCleaningTwice() {
        cleaning.setStatus("DONE");
        assertThatIllegalArgumentException().isThrownBy(() -> service.completeTask(55)).withMessageContaining("hoàn thành");
        verifyNoInteractions(stalls);
    }
}
