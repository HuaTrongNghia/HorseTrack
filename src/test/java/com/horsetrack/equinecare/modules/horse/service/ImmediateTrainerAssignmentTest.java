package com.horsetrack.equinecare.modules.horse.service;

import com.horsetrack.equinecare.modules.assignment.service.AssignmentRequestWriter;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.dto.HorseAssignTrainerRequestDTO;
import com.horsetrack.equinecare.modules.horse.entity.*;
import com.horsetrack.equinecare.modules.horse.repository.*;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.training.entity.TrainingPlan;
import com.horsetrack.equinecare.modules.training.repository.TrainingPlanRepository;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import java.time.LocalDateTime;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ImmediateTrainerAssignmentTest {
    HorseRepository horses=mock(HorseRepository.class);
    UserRepository users=mock(UserRepository.class);
    TrainingPlanRepository plans=mock(TrainingPlanRepository.class);
    AppNotificationService notifications=mock(AppNotificationService.class);
    AssignmentRequestWriter assignments=mock(AssignmentRequestWriter.class);
    com.horsetrack.equinecare.modules.training.service.TrainingLockHandler locks=mock(com.horsetrack.equinecare.modules.training.service.TrainingLockHandler.class);
    HorseAccessGuard access=mock(HorseAccessGuard.class);
    User manager=User.builder().userId(1).username("manager").roleName("Club Manager").fullName("Manager").build();
    User prior=User.builder().userId(2).roleName("Trainer").fullName("Prior").isActive(true).emailVerifiedAt(LocalDateTime.now()).build();
    User next=User.builder().userId(3).roleName("Trainer").fullName("Next").isActive(true).emailVerifiedAt(LocalDateTime.now()).build();
    Horse horse=Horse.builder().horseId(7).horseName("Ánh Dương").owner(User.builder().userId(9).build())
            .stall(Stall.builder().stallId(5).build()).assignedTrainer(prior).build();
    HorseServiceImpl service=new HorseServiceImpl(horses,users,null,mock(HorseRegistrationRepository.class),
            mock(jakarta.persistence.EntityManager.class),mock(AuditTrail.class),locks,access,plans,notifications,assignments,null,null,null,null,mock(HorsePhotoService.class), null);
    @BeforeEach void setup() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("manager",null,List.of(new SimpleGrantedAuthority("Club Manager"))));
        when(users.findByUsername("manager")).thenReturn(Optional.of(manager));
        when(horses.findById(7)).thenReturn(Optional.of(horse));
        when(horses.findByIdForUpdate(7)).thenReturn(Optional.of(horse));
        when(users.findById(3)).thenReturn(Optional.of(next));
        when(users.findByIdForUpdate(2)).thenReturn(Optional.of(prior));
        when(users.findByIdForUpdate(3)).thenReturn(Optional.of(next));
        when(horses.save(any())).thenReturn(horse);
    }
    @AfterEach void cleanup() {SecurityContextHolder.clearContext();}
    HorseAssignTrainerRequestDTO request() {var r=new HorseAssignTrainerRequestDTO();r.setTrainerId(3);return r;}
    @Test void assignmentChangesImmediatelyAndNotifiesBothTrainersAndManager() {
        var dto=service.assignTrainer(7,request());
        assertThat(horse.getAssignedTrainer()).isSameAs(next);
        assertThat(dto.getAssignedTrainerId()).isEqualTo(3);
        verify(assignments,never()).openTrainerHorse(any(),any(),any(),any());
        for(User recipient:List.of(prior,next,manager)) verify(notifications).push(eq(recipient),eq("TRAINER_ASSIGNMENT"),anyString(),anyString(),anyString());
    }
    @Test void trainerLocksPrecedeHorseWriteAndCapacityCount() {
        service.assignTrainer(7,request());
        var order=inOrder(users,horses);
        order.verify(users).findByIdForUpdate(2);
        order.verify(users).findByIdForUpdate(3);
        order.verify(horses).findByIdForUpdate(7);
        order.verify(horses).countByAssignedTrainer_UserId(3);
    }
    @Test void fiveActualHorsesBlockAssignmentEvenIfAnOldReleaseIsPending() {
        when(horses.countByAssignedTrainer_UserId(3)).thenReturn(5L);
        when(assignments.pendingReleases(3)).thenReturn(1);
        assertThatThrownBy(()->service.assignTrainer(7,request())).isInstanceOf(IllegalArgumentException.class);
        assertThat(horse.getAssignedTrainer()).isSameAs(prior);
        verifyNoInteractions(notifications);
    }
    @Test void openPlanBlocksInitialAssignmentAsWellAsTransfer() {
        horse.setAssignedTrainer(null);
        when(plans.findByHorse_HorseIdAndStatus(7,"ACTIVE")).thenReturn(List.of(TrainingPlan.builder().status("ACTIVE").build()));
        assertThatThrownBy(()->service.assignTrainer(7,request())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("giáo án");
        assertThat(horse.getAssignedTrainer()).isNull();
    }
    @Test void releaseIsImmediateAndNotifiesPriorTrainer() {
        service.unassignTrainer(7);
        assertThat(horse.getAssignedTrainer()).isNull();
        verify(assignments,never()).openTrainerRelease(any(),any(),any());
        verify(notifications).push(eq(prior),eq("TRAINER_ASSIGNMENT"),anyString(),anyString(),anyString());
    }
    @Test void medicalUpdateLocksHorseBeforeWithdrawingAnyRaceSeat() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("manager",null,List.of(new SimpleGrantedAuthority("Veterinarian"))));
        var request=new com.horsetrack.equinecare.modules.horse.dto.HorseUpdateRequestDTO();request.setIsLocked(true);
        service.updateHorse(7,request);
        var order=inOrder(horses,locks);
        order.verify(horses).findByIdForUpdate(7);
        order.verify(locks).onHorseLocked(eq(horse),anyString());
        verify(horses,never()).findById(7);
    }
    @Test void internalTrainingLockAlsoUsesTheSameHorseLock() {
        service.lockHorseTraining(7,"Vet lock");
        verify(horses).findByIdForUpdate(7);
        verify(horses,never()).findById(7);
    }
}
