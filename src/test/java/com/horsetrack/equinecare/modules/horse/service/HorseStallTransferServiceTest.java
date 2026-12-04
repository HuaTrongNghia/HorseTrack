package com.horsetrack.equinecare.modules.horse.service;

import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.GroomProfile;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.GroomProfileRepository;
import com.horsetrack.equinecare.modules.care.entity.CareTask;
import com.horsetrack.equinecare.modules.care.repository.CareTaskRepository;
import com.horsetrack.equinecare.modules.horse.dto.HorseStallTransferRequest;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.entity.Stall;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.horse.repository.StallRepository;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HorseStallTransferServiceTest {
    private final HorseRepository horses = mock(HorseRepository.class);
    private final StallRepository stalls = mock(StallRepository.class);
    private final CareTaskRepository tasks = mock(CareTaskRepository.class);
    private final GroomProfileRepository grooms = mock(GroomProfileRepository.class);
    private final AppNotificationService notifications = mock(AppNotificationService.class);
    private final AuditTrail audit = mock(AuditTrail.class);
    private final HorseStallTransferService service =
            new HorseStallTransferService(horses, stalls, tasks, grooms, notifications, audit);

    private final Stall source = Stall.builder().stallId(9).stallCode("A-9").barnZone("A").cleanStatus("CLEAN").build();
    private final Stall target = Stall.builder().stallId(2).stallCode("B-2").barnZone("B").cleanStatus("CLEAN").build();
    private final Horse horse = Horse.builder().horseId(21).horseName("Vega").stall(source).build();
    private final User prior = User.builder().userId(12).fullName("A Groom").build();
    private final User next = User.builder().userId(13).fullName("B Groom").build();

    @BeforeEach
    void setup() {
        when(horses.findByIdForUpdate(21)).thenReturn(Optional.of(horse));
        when(stalls.findByIdForUpdate(9)).thenReturn(Optional.of(source));
        when(stalls.findByIdForUpdate(2)).thenReturn(Optional.of(target));
        when(grooms.findActiveGroomsInZone("A")).thenReturn(List.of(GroomProfile.builder().user(prior).build()));
        when(grooms.findActiveGroomsInZone("B")).thenReturn(List.of(GroomProfile.builder().user(next).build()));
    }

    @Test
    void handsOverBothOpenStatusesAndPreservesPayloadAndHistory() {
        CareTask feeding = task("TODO");
        CareTask medication = task("IN_PROGRESS");
        CareTask done = task("DONE");
        CareTask skipped = task("SKIPPED");
        when(tasks.findOpenForUpdate(21)).thenAnswer(call ->
                List.of(feeding, medication, done, skipped).stream()
                        .filter(task -> List.of("TODO", "IN_PROGRESS").contains(task.getStatus())).toList());

        var result = service.transfer(21, new HorseStallTransferRequest(2, null, "Theo dõi"));
        assertThat(result.oldStallId()).isEqualTo(9);
        assertThat(result.newStallId()).isEqualTo(2);
        assertThat(result.groomId()).isEqualTo(13);
        assertThat(result.transferredTaskCount()).isEqualTo(2);
        assertThat(horse.getStall()).isSameAs(target);
        assertThat(source.getCleanStatus()).isEqualTo("NEEDS_CLEANING");
        for (CareTask task : List.of(feeding, medication)) {
            assertThat(task.getGroom()).isSameAs(next);
            assertThat(task.getStall()).isSameAs(target);
            assertThat(task.getInstructions()).isEqualTo("Thức ăn 2 kg");
            assertThat(task.getDietNote()).isEqualTo("Y tế");
            assertThat(task.getIsMedicalDiet()).isTrue();
            assertThat(task.getNotes()).isEqualTo("KP-15-MORNING: dose");
            assertThat(task.getWarningNote()).isEqualTo("SLA");
            assertThat(task.getScheduledTime()).isEqualTo(LocalTime.NOON);
            assertThat(task.getTaskDate()).isEqualTo(LocalDate.of(2026, 12, 3));
        }
        assertThat(feeding.getStatus()).isEqualTo("TODO");
        assertThat(medication.getStatus()).isEqualTo("IN_PROGRESS");
        for (CareTask task : List.of(done, skipped)) {
            assertThat(task.getGroom()).isSameAs(prior);
            assertThat(task.getStall()).isSameAs(source);
        }
        var locks = inOrder(horses, stalls, tasks);
        locks.verify(horses).findByIdForUpdate(21);
        locks.verify(stalls).findByIdForUpdate(2);
        locks.verify(stalls).findByIdForUpdate(9);
        locks.verify(stalls).existsByIdAndHorseIsNotNull(2);
        locks.verify(tasks).findOpenForUpdate(21);
        verify(notifications).pushAll(argThat(users -> users.size() == 2 && users.containsAll(List.of(prior, next))),
                eq("HORSE_STALL_TRANSFERRED"), anyString(), contains("Theo dõi"), eq("/groom"));
        verify(audit).record(eq("TRANSFER_HORSE_STALL"), eq("Horses"), contains("9"), contains("transferredTaskCount=2"));
    }

    @Test
    void deterministicallySelectsOneOldZoneGroomAndCancelsStaleCleaning() {
        User another = User.builder().userId(99).fullName("Another").build();
        when(grooms.findActiveGroomsInZone("A")).thenReturn(List.of(
                GroomProfile.builder().user(another).build(), GroomProfile.builder().user(prior).build()));
        CareTask stale = CareTask.builder().taskId(50).stall(source).groom(another).taskType("CLEAN").status("TODO").build();
        when(tasks.findOpenStallCleaningForUpdate(9)).thenReturn(List.of(stale));
        service.transfer(21, new HorseStallTransferRequest(2, null, null));
        assertThat(stale.getStatus()).isEqualTo("SKIPPED");
        verify(tasks).save(argThat(t -> t.getGroom() == prior && t.getHorse() == null && t.getStall() == source));
        verify(notifications).push(eq(prior), eq("STALL_CLEANING_ASSIGNED"), anyString(), anyString(), eq("/groom"));
    }

    @Test
    void createsTodaysCleaningForOldZoneWithoutHorse() {
        service.transfer(21, new HorseStallTransferRequest(2, null, null));
        var captured = org.mockito.ArgumentCaptor.forClass(CareTask.class);
        verify(tasks).save(captured.capture());
        CareTask cleaning = captured.getValue();
        assertThat(cleaning.getHorse()).isNull();
        assertThat(cleaning.getStall()).isSameAs(source);
        assertThat(cleaning.getGroom()).isSameAs(prior);
        assertThat(cleaning.getTaskDate()).isEqualTo(LocalDate.now());
        assertThat(cleaning.getTaskType()).isEqualTo("CLEAN");
        assertThat(cleaning.getStatus()).isEqualTo("TODO");
        verify(notifications).push(eq(prior), eq("STALL_CLEANING_ASSIGNED"), anyString(), contains("A-9"), eq("/groom"));
    }

    @Test
    void leavesLegacyCleaningAtOldStallAndHandsOverOnlyHorseCare() {
        CareTask cleaning = task("TODO");
        cleaning.setTaskType("CLEAN");
        CareTask feeding = task("TODO");
        when(tasks.findOpenForUpdate(21)).thenReturn(List.of(cleaning, feeding));
        var result = service.transfer(21, new HorseStallTransferRequest(2, null, null));
        assertThat(cleaning.getStatus()).isEqualTo("SKIPPED");
        assertThat(cleaning.getNotes()).isEqualTo("KP-15-MORNING: dose");
        assertThat(cleaning.getStall()).isSameAs(source);
        assertThat(cleaning.getGroom()).isSameAs(prior);
        assertThat(feeding.getStall()).isSameAs(target);
        assertThat(result.transferredTaskCount()).isEqualTo(1);
    }

    @Test
    void requiresActiveOldZoneGroomBeforeMovingHorse() {
        when(grooms.findActiveGroomsInZone("A")).thenReturn(List.of());
        assertRejected(new HorseStallTransferRequest(2, null, null), "khu chuồng cũ");
    }

    @Test
    void rejectsNewOccupancySeenAfterLock() {
        when(stalls.existsByIdAndHorseIsNotNull(2)).thenReturn(true);
        assertRejected(new HorseStallTransferRequest(2, 13, null), "đã có ngựa");
    }

    @ParameterizedTest
    @ValueSource(strings = {"NEEDS_CLEANING", "MAINTENANCE"})
    void refusesUncleanStall(String status) {
        target.setCleanStatus(status);
        assertRejected(new HorseStallTransferRequest(2, null, null), "CLEAN");
    }

    @Test
    void rejectsGroomFromTheSourceZone() {
        assertRejected(new HorseStallTransferRequest(2, 12, null), "khu");
    }

    @Test
    void requiresExplicitSelectionWhenSeveralGroomsAreEligible() {
        when(grooms.findActiveGroomsInZone("B")).thenReturn(List.of(
                GroomProfile.builder().user(next).build(),
                GroomProfile.builder().user(User.builder().userId(14).build()).build()));
        assertRejected(new HorseStallTransferRequest(2, null, null), "chọn Groom");
    }

    @Test
    void notifiesGroomOnlyOnceForSameZoneTransfer() {
        target.setBarnZone("A");
        service.transfer(21, new HorseStallTransferRequest(2, 12, null));
        verify(notifications).pushAll(argThat(users -> users.size() == 1 && users.contains(prior)),
                eq("HORSE_STALL_TRANSFERRED"), anyString(), anyString(), eq("/groom"));
    }

    @Test
    void rejectsPendingHorseAndSameStall() {
        assertRejected(new HorseStallTransferRequest(9, null, null), "khác");
        horse.setLatestRegistrationStatus("PENDING_REVIEW");
        assertRejected(new HorseStallTransferRequest(2, null, null), "đã được duyệt");
    }

    private void assertRejected(HorseStallTransferRequest request, String message) {
        assertThatIllegalArgumentException().isThrownBy(() -> service.transfer(21, request)).withMessageContaining(message);
        assertThat(horse.getStall()).isSameAs(source);
        assertThat(source.getCleanStatus()).isEqualTo("CLEAN");
        verifyNoInteractions(tasks, notifications, audit);
    }

    private CareTask task(String status) {
        return CareTask.builder().horse(horse).stall(source).groom(prior).status(status)
                .taskDate(LocalDate.of(2026, 12, 3)).scheduledTime(LocalTime.NOON)
                .instructions("Thức ăn 2 kg").notes("KP-15-MORNING: dose").warningNote("SLA")
                .dietNote("Y tế").isMedicalDiet(true).build();
    }
}
