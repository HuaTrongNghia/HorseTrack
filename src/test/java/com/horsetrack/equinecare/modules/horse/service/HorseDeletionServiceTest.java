package com.horsetrack.equinecare.modules.horse.service;

import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.*;
import com.horsetrack.equinecare.modules.care.repository.CareTaskRepository;
import com.horsetrack.equinecare.modules.horse.entity.*;
import com.horsetrack.equinecare.modules.horse.repository.*;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HorseDeletionServiceTest {
    final HorseRepository horses = mock(HorseRepository.class);
    final HorseDeletionRequestRepository requests = mock(HorseDeletionRequestRepository.class);
    final HorseDeletionGuard guard = mock(HorseDeletionGuard.class);
    final UserRepository users = mock(UserRepository.class);
    final GroomProfileRepository grooms = mock(GroomProfileRepository.class);
    final StallRepository stalls = mock(StallRepository.class);
    final CareTaskRepository tasks = mock(CareTaskRepository.class);
    final AppNotificationService notifications = mock(AppNotificationService.class);
    final AuditTrail audit = mock(AuditTrail.class);
    final EntityManager em = mock(EntityManager.class);
    final HorseDeletionService service = new HorseDeletionService(horses, requests, guard, users, grooms, stalls, tasks, notifications, audit, em);
    final User owner = User.builder().userId(1).username("owner").roleName("Horse Owner").build();
    final User manager = User.builder().userId(2).username("manager").roleName("Club Manager").build();
    final Horse horse = Horse.builder().horseId(10).horseName("Vega").owner(owner).build();
    final HorseDeletionRequest pending = HorseDeletionRequest.builder().requestId(7).horseId(10).ownerId(1).horseName("Vega").reason("Moving away").status("PENDING").build();
    @BeforeEach void setup() {
        when(users.findByUsername("owner")).thenReturn(Optional.of(owner));
        when(users.findByUsername("manager")).thenReturn(Optional.of(manager));
        when(horses.findByIdForUpdate(10)).thenReturn(Optional.of(horse));
        when(requests.findHorseIdByRequestId(7)).thenReturn(Optional.of(10));
        when(requests.findByIdForUpdate(7)).thenReturn(Optional.of(pending));
        when(requests.save(any())).thenAnswer(inv -> inv.getArgument(0));
        login("owner");
    }
    @AfterEach void cleanup() { SecurityContextHolder.clearContext(); }
    void login(String name) { SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(name, "unused")); }
    @Test void anotherOwnerCannotRequestDeletion() {
        horse.setOwner(User.builder().userId(99).build());
        assertThatThrownBy(() -> service.request(10, "Moving away")).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(guard);
        verify(requests, never()).save(any());
    }
    @Test void pendingRequestCannotBeDuplicated() {
        when(requests.existsByHorseIdAndStatus(10, "PENDING")).thenReturn(true);
        assertThatIllegalArgumentException().isThrownBy(() -> service.request(10, "Moving away"));
        verify(requests, never()).save(any());
    }
    @Test void requestBlockedByOngoingWorkOrDebt() {
        doThrow(new IllegalArgumentException("Unpaid invoice")).when(guard).assertDeletable(10);
        assertThatIllegalArgumentException().isThrownBy(() -> service.request(10, "Moving away"));
        verify(requests, never()).save(any());
    }
    @Test void approvalRechecksGuardAfterRequestWasCreated() {
        login("manager");
        doThrow(new IllegalArgumentException("New training plan")).when(guard).assertDeletable(10);
        assertThatIllegalArgumentException().isThrownBy(() -> service.decide(7, true, "Approved departure"));
        assertThat(horse.getDeletedAt()).isNull();
        assertThat(pending.getStatus()).isEqualTo("PENDING");
        verifyNoInteractions(notifications);
    }
    @Test void rejectionPreservesHorseAndCanOnlyHappenOnce() {
        login("manager");
        assertThat(service.decide(7, false, "Please resolve departure").status()).isEqualTo("REJECTED");
        assertThat(horse.getDeletedAt()).isNull();
        verifyNoInteractions(guard);
        assertThatIllegalArgumentException().isThrownBy(() -> service.decide(7, false, "Rejected again"));
    }
    @Test void approvalArchivesWithoutDeletingHistoryAndNotifiesTrainer() {
        login("manager");
        User trainer = User.builder().userId(3).build();
        horse.setAssignedTrainer(trainer);
        Query query = mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyInt(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());
        assertThat(service.decide(7, true, "Approved departure").status()).isEqualTo("APPROVED");
        assertThat(horse.getDeletedAt()).isNotNull();
        assertThat(horse.getAssignedTrainer()).isNull();
        verify(horses, never()).delete(any());
        verify(notifications).pushAll(argThat(recipients -> recipients.contains(trainer)), eq("HORSE_DELETED"), anyString(), anyString(), isNull());
        verify(audit).record(eq("APPROVE_HORSE_DELETION"), anyString(), anyString(), contains("ownerReason=Moving away"));
    }
}
