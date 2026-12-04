package com.horsetrack.equinecare.modules.tournament.service;

import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.tournament.dto.PrizeDTO;
import com.horsetrack.equinecare.modules.tournament.dto.TournamentCreateDTO;
import com.horsetrack.equinecare.modules.tournament.entity.CompetitionEntry;
import com.horsetrack.equinecare.modules.tournament.entity.ExternalCompetition;
import com.horsetrack.equinecare.modules.tournament.repository.CompetitionEntryRepository;
import com.horsetrack.equinecare.modules.tournament.repository.ExternalCompetitionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TournamentRulesTest {
    private final ExternalCompetitionRepository competitions = mock(ExternalCompetitionRepository.class);
    private final CompetitionEntryRepository entries = mock(CompetitionEntryRepository.class);
    private final TournamentService service = new TournamentService(competitions, entries,
            null, null, null, mock(RaceSlotAllocator.class), mock(RaceMapper.class), mock(RaceNotifier.class), mock(AuditTrail.class));

    @BeforeEach
    void echoSavedCompetition() {
        when(competitions.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"00whdf", "123456", "!@#", "aaaaaa"})
    void rejectsInvalidTournamentNames(String name) {
        var request = request(3, prize(1, "50"));
        request.setName(name);
        assertThatIllegalArgumentException().isThrownBy(() -> service.create(request));
        verify(competitions, never()).save(any());
    }

    @Test
    void storesNormalizedUnicodeBrandAndAddressWithUnsortedNonconsecutivePrizeRanks() {
        var request = request(3, prize(4, "50"), prize(1, "100"));
        service.create(request);
        var saved = ArgumentCaptor.forClass(ExternalCompetition.class);
        verify(competitions).save(saved.capture());
        assertThat(saved.getValue().getCompetitionName()).isEqualTo("Đi tìm Ánh Sáng");
        assertThat(saved.getValue().getOrganizer()).isEqualTo("CLB B3W");
        assertThat(saved.getValue().getLocation()).isEqualTo("123 Nguyễn Huệ");
        assertThat(saved.getValue().getMinSlots()).isEqualTo(3);
        assertThat(saved.getValue().getPrizes()).containsOnlyKeys(1, 4);
    }

    @Test
    void rejectsAmountBelowFiveTimesEntryFee() {
        assertThatIllegalArgumentException().isThrownBy(() -> service.create(request(3, prize(1, "49.99"))));
    }

    @Test
    void rejectsNonDescendingAndDuplicatePrizes() {
        assertThatIllegalArgumentException().isThrownBy(() -> service.create(request(3, prize(2, "50"), prize(1, "50.00"))));
        assertThatIllegalArgumentException().isThrownBy(() -> service.create(request(3, prize(1, "50"), prize(2, "51"))));
        assertThatIllegalArgumentException().isThrownBy(() -> service.create(request(3, prize(1, "60"), prize(1, "50"))));
    }

    @Test
    void rejectsPrecisionThatWouldEraseStrictRankingInStorage() {
        assertThatIllegalArgumentException().isThrownBy(() -> service.create(request(3,
                prize(1, "50.004"), prize(2, "50.003"))));
    }

    @Test
    void rejectsMaximumBelowRequestedMinimumOnUpdate() {
        var request = request(4, prize(1, "50"));
        request.setMinSlots(5);
        var draft = ExternalCompetition.builder().status(ExternalCompetition.DRAFT).slots(6).build();
        when(competitions.findByIdForUpdate(1)).thenReturn(Optional.of(draft));

        assertThatIllegalArgumentException().isThrownBy(() -> service.update(1, request))
                .withMessageContaining("minSlots");
        assertThat(draft.getSlots()).isEqualTo(6);
        verify(competitions, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void stillReportsLegacyCapacityBelowThree(int oldSlots) {
        var legacy = ExternalCompetition.builder().status(ExternalCompetition.FINISHED).slots(oldSlots).build();
        var dto = new RaceMapper(mock(RaceSlotAllocator.class), mock(CompetitionEntryRepository.class)).toDto(legacy);
        assertThat(dto.getMinSlots()).isEqualTo(oldSlots);
        assertThat(dto.getSlots()).isEqualTo(oldSlots);
    }

    @Test
    void includesOwnerReviewWhenFinishingTournament() {
        var competition = ExternalCompetition.builder().competitionId(1).status(ExternalCompetition.PUBLISHED).build();
        when(competitions.findByIdForUpdate(1)).thenReturn(Optional.of(competition));

        service.finish(1);

        verify(entries).findByCompetition_CompetitionIdAndStatusInOrderByProposedAtAscEntryIdAsc(eq(1),
                argThat(statuses -> statuses.containsAll(List.of(CompetitionEntry.OWNER_REVIEW, CompetitionEntry.WAITLISTED))));
    }

    @Test
    void requiresPositivePrizeForFreeTournament() {
        var free = request(3, prize(1, "0"), prize(2, "0"));
        free.setEntryFee(BigDecimal.ZERO);
        assertThatIllegalArgumentException().isThrownBy(() -> service.create(free));
    }

    @Test
    void rejectsTooManyPrizesAndCapacityOutsideBounds() {
        assertThatIllegalArgumentException().isThrownBy(() -> service.create(request(3,
                prize(1, "80"), prize(2, "70"), prize(3, "60"), prize(4, "50"))));
        assertThatIllegalArgumentException().isThrownBy(() -> service.create(request(2, prize(1, "50"))));
        assertThatIllegalArgumentException().isThrownBy(() -> service.create(request(501, prize(1, "50"))));
    }

    @Test
    void rejectsPublicationForLegacyDraftWithInsufficientPrize() {
        var competition = ExternalCompetition.builder().competitionId(1).status(ExternalCompetition.DRAFT)
                .competitionName("Giải đua 2026").organizer("CLB B3W").location("123 Nguyễn Huệ")
                .startDate(LocalDate.now().plusDays(8)).registrationDeadline(LocalDate.now().plusDays(4))
                .slots(3).standardEntryFee(BigDecimal.TEN).prizes(Map.of(1, BigDecimal.ONE)).build();
        when(competitions.findByIdForUpdate(1)).thenReturn(Optional.of(competition));
        assertThatIllegalArgumentException().isThrownBy(() -> service.publish(1));
        assertThat(competition.getStatus()).isEqualTo(ExternalCompetition.DRAFT);
        verify(competitions, never()).save(any());
    }

    private static TournamentCreateDTO request(int slots, PrizeDTO... prizes) {
        var request = new TournamentCreateDTO();
        request.setName("\u00a0Đi   ti\u0300m Ánh Sáng  ");
        request.setOrganizer("CLB B3W");
        request.setLocation("123 Nguyễn Huệ");
        request.setRaceDate(LocalDate.now().plusDays(8));
        request.setRegistrationDeadline(LocalDate.now().plusDays(4));
        request.setAllowedBreeds(List.of("Arabian"));
        request.setEntryFee(BigDecimal.TEN);
        request.setSlots(slots);
        request.setPrizes(List.of(prizes));
        return request;
    }

    private static PrizeDTO prize(int rank, String amount) {
        return new PrizeDTO(rank, new BigDecimal(amount));
    }
}
