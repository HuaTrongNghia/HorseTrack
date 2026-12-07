package com.horsetrack.equinecare.modules.training.service;
import com.horsetrack.equinecare.modules.training.dto.*;
import com.horsetrack.equinecare.modules.training.entity.*;
import com.horsetrack.equinecare.modules.training.repository.*;
import com.horsetrack.equinecare.modules.training.service.impl.TrainingPlanServiceImpl;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.*;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.entity.Stall;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class OpenTrainingPlanServiceTest {
 private final TrainingPlanRepository plans=mock(TrainingPlanRepository.class);
 private final TrainingSessionRepository sessions=mock(TrainingSessionRepository.class);
 private final HorseRepository horses=mock(HorseRepository.class);
 private final UserRepository users=mock(UserRepository.class);
 private final SessionReadingView readings=mock(SessionReadingView.class);
 private final Horse horse=Horse.builder().horseId(3).horseName("Horse").stall(Stall.builder().barnZone("A").build()).build();
 private final TrainingPlanServiceImpl service=new TrainingPlanServiceImpl(plans,sessions,horses,users,mock(GroomProfileRepository.class),
  mock(com.horsetrack.equinecare.modules.horse.service.HorseAccessGuard.class),readings,mock(SessionVetLink.class),
  mock(com.horsetrack.equinecare.modules.care.service.HorseScheduleGuard.class),
  mock(com.horsetrack.equinecare.modules.tournament.service.RaceTrainingGuard.class),
  mock(com.horsetrack.equinecare.modules.audit.service.AuditTrail.class),
  mock(com.horsetrack.equinecare.modules.notification.service.AppNotificationService.class),mock(TrackSlotGuard.class),mock(SimulationView.class));
 private TrainingPlanCreateRequestDTO request() {
  return TrainingPlanCreateRequestDTO.builder().horseId(3).planName("Plan").startDate(LocalDate.now()).type("Sức bền")
   .phases(List.of(TrainingPlanPhaseDTO.builder().intensity("LOW").trackType("DIRT").targetSpeedKmh(BigDecimal.TEN).distanceM(BigDecimal.TEN).build())).build();
 }
 @Test void createAcceptsOnlyStartDateAndPersistsNoInventedEndDate() {
  SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("trainer",""));
  try {
   when(users.findByUsername("trainer")).thenReturn(Optional.of(User.builder().userId(5).build()));
   when(horses.findByIdForUpdate(3)).thenReturn(Optional.of(horse)); when(readings.defaultMaxHeartRate()).thenReturn(180);
   when(plans.save(any())).thenAnswer(i -> {TrainingPlan p=i.getArgument(0); p.setPlanId(8);return p;});
   assertThat(service.createTrainingPlan(request())).isEqualTo(8);
   var saved=org.mockito.ArgumentCaptor.forClass(TrainingPlan.class); verify(plans).save(saved.capture());
   assertThat(saved.getValue().getEndDate()).isNull();
   assertThat(TrainingPlanPhases.phaseOn(saved.getValue(),LocalDate.now().plusYears(2))).isPresent();
  } finally {SecurityContextHolder.clearContext();}
 }
 @Test void updateCanRemoveLegacyEndDateWithoutLosingScheduledSessions() {
  var plan=TrainingPlan.builder().planId(8).planName("Old").status("PENDING").horse(horse).startDate(LocalDate.now()).endDate(LocalDate.now().plusDays(10)).build();
  plan.getSessions().add(TrainingSession.builder().sessionDate(LocalDate.now().plusDays(5).atTime(10,0)).status("PENDING").build());
  when(plans.findById(8)).thenReturn(Optional.of(plan)); when(readings.defaultMaxHeartRate()).thenReturn(180);
  service.updateTrainingPlan(8,request());
  assertThat(plan.getEndDate()).isNull(); assertThat(plan.getSessions()).hasSize(1);
  assertThat(TrainingPlanPhases.toDtos(plan,180).getFirst().getEndDate()).isNull();
 }
 @Test void openPlanAllowsFutureSessionDatesThroughToAssigneeValidation() {
  var plan=TrainingPlan.builder().planId(8).status("ACTIVE").horse(horse).startDate(LocalDate.now()).build();
  when(plans.findById(8)).thenReturn(Optional.of(plan));
  var input=TrainingSessionCreateRequestDTO.builder().assignedToId(11).sessionDate(LocalDate.now().plusYears(2).atTime(10,0)).build();
  assertThatThrownBy(() -> service.addTrainingSessionToPlan(8,input))
   .isInstanceOf(com.horsetrack.equinecare.common.exception.ResourceNotFoundException.class);
  verify(users).findByIdForUpdate(11);
 }
 @Test void finitePlanStillRejectsSessionAfterItsStoredEndDate() {
  var plan=TrainingPlan.builder().planId(8).status("ACTIVE").horse(horse).startDate(LocalDate.now()).endDate(LocalDate.now().plusDays(7)).build();
  when(plans.findById(8)).thenReturn(Optional.of(plan));
  var input=TrainingSessionCreateRequestDTO.builder().assignedToId(11).sessionDate(LocalDate.now().plusDays(8).atTime(10,0)).build();
  assertThatThrownBy(() -> service.addTrainingSessionToPlan(8,input)).isInstanceOf(IllegalArgumentException.class);
  verifyNoInteractions(users);
 }
}

