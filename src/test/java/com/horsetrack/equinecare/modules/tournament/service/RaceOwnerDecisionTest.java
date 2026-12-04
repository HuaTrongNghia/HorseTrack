package com.horsetrack.equinecare.modules.tournament.service;

import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.finance.entity.Invoice;
import com.horsetrack.equinecare.modules.finance.repository.InvoiceRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.tournament.dto.ComplaintDecisionDTO;
import com.horsetrack.equinecare.modules.tournament.dto.HorseEligibilityDTO;
import com.horsetrack.equinecare.modules.tournament.dto.OwnerRaceDecisionDTO;
import com.horsetrack.equinecare.modules.tournament.dto.TrainerDecisionDTO;
import com.horsetrack.equinecare.modules.tournament.entity.CompetitionEntry;
import com.horsetrack.equinecare.modules.tournament.entity.ExternalCompetition;
import com.horsetrack.equinecare.modules.tournament.repository.CompetitionEntryRepository;
import com.horsetrack.equinecare.modules.tournament.repository.ExternalCompetitionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RaceOwnerDecisionTest {

    private final ExternalCompetitionRepository competitions = mock(ExternalCompetitionRepository.class);
    private final CompetitionEntryRepository entries = mock(CompetitionEntryRepository.class);
    private final HorseRepository horses = mock(HorseRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final HorseEligibilityService eligibility = mock(HorseEligibilityService.class);
    private final RaceSlotAllocator slots = mock(RaceSlotAllocator.class);
    private final RaceMapper mapper = mock(RaceMapper.class);
    private final RaceNotifier notifier = mock(RaceNotifier.class);
    private final RaceProposalService service = new RaceProposalService(competitions, entries, horses, users, null, null,
            eligibility, slots, mapper, notifier, null);

    private final User trainer = User.builder().userId(2).fullName("Trainer").build();
    private final User owner = User.builder().userId(3).fullName("Owner").build();
    private final Horse horse = Horse.builder().horseId(4).horseName("Horse").owner(owner).assignedTrainer(trainer).build();
    private final ExternalCompetition competition = ExternalCompetition.builder().competitionId(5)
            .status(ExternalCompetition.PUBLISHED).competitionName("Race").startDate(LocalDate.now().plusDays(8))
            .registrationDeadline(LocalDate.now().plusDays(1)).slots(3).build();
    private final CompetitionEntry entry = CompetitionEntry.builder().entryId(6).owner(owner).horse(horse)
            .competition(competition).status(CompetitionEntry.WAITING_TRAINER)
            .stageDeadline(LocalDateTime.now().plusHours(1)).deadlineReminded(true).build();

    @BeforeEach
    void setUp() {
        when(entries.findCompetitionId(6)).thenReturn(Optional.of(5));
        when(entries.findById(6)).thenReturn(Optional.of(entry));
        when(competitions.findByIdForUpdate(5)).thenReturn(Optional.of(competition));
    }

    @AfterEach
    void clearUser() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void trainerRejectionPreservesOpinionAndKeepsSeatUntilRegistrationCloses() {
        signIn(trainer);
        TrainerDecisionDTO decision = new TrainerDecisionDTO();
        decision.setApprove(false);
        decision.setReasonCode("OTHER");
        decision.setNote("Needs more preparation");

        service.trainerDecision(6, decision);

        assertEquals("OWNER_REVIEW", entry.getStatus());
        assertTrue(CompetitionEntry.HOLDING.contains(entry.getStatus()));
        assertEquals(competition.registrationCloseAt(), entry.getStageDeadline());
        assertFalse(entry.getDeadlineReminded());
        assertFalse(entry.getTrainerApproved());
        assertEquals("OTHER", entry.getTrainerReasonCode());
        assertEquals("Needs more preparation", entry.getTrainerNote());
        verifyNoInteractions(slots);
    }

    @Test
    void trainerRejectionAllowsExactlyTwoDaysWhenRegistrationStaysOpen() {
        signIn(trainer);
        competition.setRegistrationDeadline(LocalDate.now().plusDays(7));
        TrainerDecisionDTO decision = new TrainerDecisionDTO();
        decision.setApprove(false);
        decision.setReasonCode("NOT_FIT");

        service.trainerDecision(6, decision);

        assertEquals(entry.getTrainerDecidedAt().plusDays(2), entry.getStageDeadline());
    }

    @Test
    void mapperExposesActionsOnlyWhileTheOwnerReviewIsOpen() {
        startOwnerReview();
        var realMapper = new RaceMapper(slots, entries);
        var open = realMapper.toDto(entry);
        assertTrue(open.getHoldingSlot());
        assertEquals(entry.getStageDeadline(), open.getStageDeadline());
        assertEquals(List.of(OwnerRaceDecisionDTO.Action.KEEP, OwnerRaceDecisionDTO.Action.CHANGE,
                OwnerRaceDecisionDTO.Action.CANCEL), open.getOwnerDecisionActions());
        assertFalse(open.getCanComplain());

        entry.setStageDeadline(LocalDateTime.now().minusMinutes(1));
        assertTrue(realMapper.toDto(entry).getOwnerDecisionActions().isEmpty());
    }

    @Test
    void keepPreservesTheRejectionAndContinuesToVetWithoutComplaint() {
        signIn(owner);
        startOwnerReview();
        when(entries.findHorseId(6)).thenReturn(Optional.of(4));
        when(horses.findByIdForUpdate(4)).thenReturn(Optional.of(horse));
        when(slots.getVetDays()).thenReturn(3);

        service.ownerDecision(6, ownerDecision(OwnerRaceDecisionDTO.Action.KEEP, null));

        assertEquals(CompetitionEntry.WAITING_VET_EXAM, entry.getStatus());
        assertFalse(entry.getTrainerApproved());
        assertEquals("NOT_FIT", entry.getTrainerReasonCode());
        assertNull(entry.getComplaintStatus());
        verify(notifier).notify(eq(trainer), anyString(), anyString());
        verify(notifier).notifyRole(eq("Veterinarian"), anyString(), anyString());
        assertThrows(IllegalArgumentException.class,
                () -> service.ownerDecision(6, ownerDecision(OwnerRaceDecisionDTO.Action.KEEP, null)));
    }

    @Test
    void changeFlushesTheOldEntryAndTransfersItsSeatToTheReplacement() {
        signIn(owner);
        startOwnerReview();
        entry.setSlotHeldAt(LocalDateTime.now().minusHours(2));
        Horse replacement = Horse.builder().horseId(7).horseName("Replacement").owner(owner).assignedTrainer(trainer).build();
        when(horses.findByIdForUpdate(7)).thenReturn(Optional.of(replacement));
        when(eligibility.evaluate(replacement, competition)).thenReturn(HorseEligibilityDTO.builder().eligible(true).build());
        var successor = org.mockito.ArgumentCaptor.forClass(CompetitionEntry.class);

        var allocator = new RaceSlotAllocator(competitions, entries, eligibility, null, notifier);
        var realService = new RaceProposalService(competitions, entries, horses, users, null, null,
                eligibility, allocator, mapper, notifier, null);
        realService.ownerDecision(6, ownerDecision(OwnerRaceDecisionDTO.Action.CHANGE, 7));

        assertEquals(CompetitionEntry.CANCELLED, entry.getStatus());
        assertEquals("NOT_FIT", entry.getTrainerReasonCode());
        assertNotNull(entry.getClosedReason());
        var order = inOrder(entries);
        order.verify(entries).saveAndFlush(entry);
        order.verify(entries).save(successor.capture());
        assertSame(replacement, successor.getValue().getHorse());
        assertEquals(CompetitionEntry.WAITING_TRAINER, successor.getValue().getStatus());
        assertEquals(6, successor.getValue().getReplacesEntryId());
        assertEquals(entry.getSlotHeldAt(), successor.getValue().getSlotHeldAt());
        assertNull(successor.getValue().getTrainerApproved());
        verify(entries, never()).findByCompetition_CompetitionIdAndStatusInOrderByProposedAtAscEntryIdAsc(
                5, List.of(CompetitionEntry.WAITLISTED));
        verify(notifier).notify(eq(trainer), contains("Cần xác nhận"), anyString());
    }

    @Test
    void cancelReleasesTheSeatToTheWaitlist() {
        signIn(owner);
        startOwnerReview();
        var allocator = new RaceSlotAllocator(competitions, entries, eligibility, null, notifier);
        var realService = new RaceProposalService(competitions, entries, horses, users, null, null,
                eligibility, allocator, mapper, notifier, null);
        CompetitionEntry waiting = CompetitionEntry.builder().entryId(7).competition(competition)
                .status(CompetitionEntry.WAITLISTED).horse(horse).owner(owner).build();
        when(entries.findByCompetition_CompetitionIdAndStatusInOrderByProposedAtAscEntryIdAsc(5,
                List.of(CompetitionEntry.WAITLISTED))).thenReturn(List.of(waiting));

        realService.ownerDecision(6, ownerDecision(OwnerRaceDecisionDTO.Action.CANCEL, null));

        assertEquals(CompetitionEntry.CANCELLED, entry.getStatus());
        assertEquals(CompetitionEntry.WAITING_TRAINER, waiting.getStatus());
    }

    @Test
    void ownerDecisionRejectsSomeoneElsesProposal() {
        signIn(User.builder().userId(17).build());
        startOwnerReview();

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.ownerDecision(6, ownerDecision(OwnerRaceDecisionDTO.Action.CANCEL, null)));
        assertEquals(CompetitionEntry.OWNER_REVIEW, entry.getStatus());
        verifyNoInteractions(slots);
    }

    @Test
    void ownerDecisionRejectsExpiredProposal() {
        signIn(owner);
        startOwnerReview();
        entry.setStageDeadline(LocalDateTime.now().minusMinutes(1));

        assertThrows(IllegalArgumentException.class,
                () -> service.ownerDecision(6, ownerDecision(OwnerRaceDecisionDTO.Action.CANCEL, null)));
        assertEquals(CompetitionEntry.OWNER_REVIEW, entry.getStatus());
        verifyNoInteractions(slots);
    }

    @Test
    void jobExpiresOwnerReviewAndPromotesWaitlist() {
        startOwnerReview();
        var now = LocalDateTime.now();
        entry.setStageDeadline(now);
        var allocator = new RaceSlotAllocator(competitions, entries, eligibility, null, notifier);
        var job = new RaceProposalJob(competitions, entries, eligibility, allocator, notifier);
        CompetitionEntry waiting = CompetitionEntry.builder().entryId(7).competition(competition)
                .status(CompetitionEntry.WAITLISTED).horse(horse).owner(owner).build();
        when(competitions.findIdsByStatus(ExternalCompetition.PUBLISHED)).thenReturn(List.of(5));
        when(entries.findByCompetition_CompetitionIdAndStatusInOrderByProposedAtAscEntryIdAsc(5,
                CompetitionEntry.IN_STAGE)).thenAnswer(call -> CompetitionEntry.IN_STAGE.contains(entry.getStatus())
                ? List.of(entry) : List.of());
        when(entries.findByCompetition_CompetitionIdAndStatusInOrderByProposedAtAscEntryIdAsc(5,
                List.of(CompetitionEntry.WAITLISTED))).thenAnswer(call -> CompetitionEntry.WAITLISTED.equals(waiting.getStatus())
                ? List.of(waiting) : List.of());

        assertEquals(1, job.run(now).get("expired"));

        assertEquals(CompetitionEntry.OWNER_EXPIRED, entry.getStatus());
        assertEquals(CompetitionEntry.WAITING_TRAINER, waiting.getStatus());
        verify(notifier).notify(eq(owner), contains("Quá hạn"), anyString());
    }

    @Test
    void managerCannotRestoreAnOldComplaintWhenAllSeatsAreHeld() {
        signIn(User.builder().userId(17).build());
        entry.setStatus(CompetitionEntry.TRAINER_REJECTED);
        entry.setComplaintStatus(CompetitionEntry.COMPLAINT_PENDING);
        when(slots.holding(5)).thenReturn(3L);
        var decision = new ComplaintDecisionDTO();
        decision.setAccept(true);

        assertThrows(IllegalArgumentException.class, () -> service.complaintDecision(6, decision));

        assertEquals(CompetitionEntry.TRAINER_REJECTED, entry.getStatus());
        assertEquals(CompetitionEntry.COMPLAINT_PENDING, entry.getComplaintStatus());
        verify(entries, never()).save(any());
    }

    private void startOwnerReview() {
        entry.setStatus(CompetitionEntry.OWNER_REVIEW);
        entry.setTrainer(trainer);
        entry.setTrainerApproved(false);
        entry.setTrainerReasonCode("NOT_FIT");
        entry.setStageDeadline(LocalDateTime.now().plusHours(1));
    }

    private static OwnerRaceDecisionDTO ownerDecision(OwnerRaceDecisionDTO.Action action, Integer horseId) {
        OwnerRaceDecisionDTO decision = new OwnerRaceDecisionDTO();
        decision.setAction(action);
        decision.setHorseId(horseId);
        return decision;
    }

    @Test
    void changeRejectsAnotherOwnersHorseWithoutClosingCurrentEntry() {
        signIn(owner);
        startOwnerReview();
        Horse replacement = Horse.builder().horseId(7).horseName("Other horse")
                .owner(User.builder().userId(17).build()).assignedTrainer(trainer).build();
        when(horses.findByIdForUpdate(7)).thenReturn(Optional.of(replacement));

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.ownerDecision(6, ownerDecision(OwnerRaceDecisionDTO.Action.CHANGE, 7)));

        assertEquals(CompetitionEntry.OWNER_REVIEW, entry.getStatus());
        verify(entries, never()).saveAndFlush(any());
        verifyNoInteractions(slots);
    }

    @Test
    void keepRequiresCurrentHorseOwnership() {
        signIn(owner);
        startOwnerReview();
        horse.setOwner(User.builder().userId(17).build());
        when(entries.findHorseId(6)).thenReturn(Optional.of(4));
        when(horses.findByIdForUpdate(4)).thenReturn(Optional.of(horse));

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.ownerDecision(6, ownerDecision(OwnerRaceDecisionDTO.Action.KEEP, null)));

        assertEquals(CompetitionEntry.OWNER_REVIEW, entry.getStatus());
        verifyNoInteractions(slots);
    }

    @Test
    void keepRequiresTheHorseStillQualifies() {
        signIn(owner);
        startOwnerReview();
        when(entries.findHorseId(6)).thenReturn(Optional.of(4));
        when(horses.findByIdForUpdate(4)).thenReturn(Optional.of(horse));
        when(eligibility.failures(horse, competition)).thenReturn(List.of("No longer eligible"));

        assertThrows(IllegalArgumentException.class,
                () -> service.ownerDecision(6, ownerDecision(OwnerRaceDecisionDTO.Action.KEEP, null)));

        assertEquals(CompetitionEntry.OWNER_REVIEW, entry.getStatus());
        verifyNoInteractions(slots);
    }

    @Test
    void keptProposalUsesExistingVetAndPaymentTransitions() {
        signIn(owner);
        startOwnerReview();
        entry.setEntryFeeCharged(new BigDecimal("500000"));
        when(entries.findHorseId(6)).thenReturn(Optional.of(4));
        when(horses.findByIdForUpdate(4)).thenReturn(Optional.of(horse));
        when(slots.getVetDays()).thenReturn(3);
        when(slots.getPaymentDays()).thenReturn(2);
        var invoices = mock(InvoiceRepository.class);
        when(invoices.save(any(Invoice.class))).thenAnswer(call -> call.getArgument(0));
        var realService = new RaceProposalService(competitions, entries, horses, users, invoices, null,
                eligibility, slots, mapper, notifier, null);

        realService.ownerDecision(6, ownerDecision(OwnerRaceDecisionDTO.Action.KEEP, null));
        entry.setVetPassed(true);
        realService.afterVetExam(entry);

        assertEquals(CompetitionEntry.WAITING_PAYMENT, entry.getStatus());
        assertEquals(Invoice.UNPAID, entry.getInvoice().getPaymentStatus());
        entry.getInvoice().setInvoiceId(41);
        when(entries.findFirstByInvoice_InvoiceId(41)).thenReturn(Optional.of(entry));
        realService.onInvoicePaid(entry.getInvoice());

        assertEquals(CompetitionEntry.REGISTERED, entry.getStatus());
        assertFalse(entry.getTrainerApproved());
    }

    private void signIn(User user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("actor", null));
        when(users.findByUsername("actor")).thenReturn(Optional.of(user));
    }
}
