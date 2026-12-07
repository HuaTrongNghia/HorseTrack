package com.horsetrack.equinecare.modules.tournament.service;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.tournament.entity.*;
import com.horsetrack.equinecare.modules.tournament.repository.CompetitionEntryRepository;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class OpenPlanRaceGuardTest {
 @Test void openHighIntensityPlanStillRejectsAnUpcomingConfirmedRace() {
  var repo=mock(CompetitionEntryRepository.class); var guard=new RaceTrainingGuard(repo);
  var horse=Horse.builder().horseId(3).horseName("Horse").build();
  var race=ExternalCompetition.builder().competitionName("Race").startDate(LocalDate.now().plusYears(2)).build();
  when(repo.findByHorseAndRaceDateBetween(eq(3),anyCollection(),any(),any()))
   .thenReturn(List.of(CompetitionEntry.builder().entryId(5).competition(race).status(CompetitionEntry.REGISTERED).build()));
  assertThatThrownBy(() -> guard.assertAllowed(horse,LocalDate.now(),null,"HIGH","create"))
   .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Race");
 }
 @Test void openLowIntensityPlanDoesNotRejectRacePreparation() {
  var guard=new RaceTrainingGuard(mock(CompetitionEntryRepository.class));
  assertThatCode(() -> guard.assertAllowed(Horse.builder().horseId(3).build(),LocalDate.now(),null,"LOW","create")).doesNotThrowAnyException();
 }
}
