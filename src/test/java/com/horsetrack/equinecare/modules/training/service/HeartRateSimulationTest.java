package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.common.exception.ConflictException;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.training.dto.SessionReadingRequestDTO;
import com.horsetrack.equinecare.modules.training.dto.SessionRecoveryRequestDTO;
import com.horsetrack.equinecare.modules.training.dto.TrainingSessionDTO;
import com.horsetrack.equinecare.modules.training.entity.SessionReading;
import com.horsetrack.equinecare.modules.training.entity.TrainingAlert;
import com.horsetrack.equinecare.modules.training.entity.TrainingSession;
import com.horsetrack.equinecare.modules.training.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HeartRateSimulationTest {
    @Mock TrainingSessionRepository sessions;
    @Mock SessionReadingRepository readings;
    @Mock TrainingAlertRepository alertRepository;
    @Mock TrainingPlanAdjustmentRepository adjustments;
    @Mock AuditTrail audit;
    final List<TrainingAlert> alerts = new ArrayList<>();
    final List<SessionReading> saved = new ArrayList<>();
    HeartRateSimulationService service;
    TrainingSession session;

    @BeforeEach
    void setUp() {
        service = new HeartRateSimulationService(sessions, readings, alertRepository, adjustments,
                new SessionReadingView(mock(SessionReadingRepository.class)), audit);
        session = TrainingSession.builder().sessionId(24).status("IN_PROGRESS").activityType("Phi nước kiệu")
                .minHeartRate(60).maxHeartRate(160).maxSpeedKmh(new BigDecimal("40")).totalDistanceM(new BigDecimal("1200.00")).build();
        when(alertRepository.save(any())).thenAnswer(i -> {
            TrainingAlert a = i.getArgument(0);
            a.setAlertId((long) alerts.size() + 1);
            alerts.add(a);
            return a;
        });
        when(alertRepository.findBySession_SessionIdOrderByAlertIdAsc(24)).thenAnswer(i -> alerts);
        when(readings.save(any())).thenAnswer(i -> {
            saved.add(i.getArgument(0));
            return i.getArgument(0);
        });
    }

    private SessionReadingRequestDTO reading(int heartRate, String speed) {
        var r = new SessionReadingRequestDTO();
        r.setHeartRate(heartRate);
        r.setSpeedKmh(new BigDecimal(speed));
        r.setSimulated(true);
        return r;
    }

    private SessionRecoveryRequestDTO recovery(int heartRate) {
        var r = new SessionRecoveryRequestDTO();
        r.setHeartRate(heartRate);
        r.setSimulated(true);
        return r;
    }

    @Test
    void fiveConsecutiveExceededReadingsPauseOnceAndEveryFifthAddsAnAlert() {
        AtomicInteger notified = new AtomicInteger();
        for (int i = 0; i < 4; i++) service.addReading(session, reading(175, "30"), r -> notified.incrementAndGet());
        assertThat(session.getStatus()).isEqualTo("IN_PROGRESS");
        assertThat(session.getConsecutiveExceedCount()).isEqualTo(4);

        service.addReading(session, reading(175, "30"), r -> notified.incrementAndGet());
        assertThat(session.getStatus()).isEqualTo("PAUSED_PENDING_TRAINER");
        assertThat(session.getPausedReason()).contains("5 lần liên tiếp");
        assertThat(alerts).singleElement().satisfies(a -> assertThat(a.getStatus()).isEqualTo(TrainingAlert.UNSEEN));
        BigDecimal pausedDistance = session.getDistanceCoveredM();

        for (int i = 0; i < 5; i++) service.addReading(session, reading(178, "30"), r -> notified.incrementAndGet());
        assertThat(alerts).hasSize(2);
        assertThat(alerts.get(1).getExceedCount()).isEqualTo(10);
        assertThat(notified).hasValue(2);
        assertThat(session.getDistanceCoveredM()).isEqualByComparingTo(pausedDistance);
        assertThat(saved).allMatch(r -> Boolean.TRUE.equals(r.getSimulated()));
    }

    @Test
    void anInRangeReadingResetsTheCountAndDistanceMovesThroughSegmentsInOrder() {
        service.addReading(session, reading(175, "30"), r -> {});
        service.addReading(session, reading(175, "30"), r -> {});
        service.addReading(session, reading(120, "36"), r -> {});
        assertThat(session.getConsecutiveExceedCount()).isZero();
        assertThat(session.getDistanceCoveredM()).isEqualByComparingTo("266.66");

        for (int i = 0; i < 20; i++) service.addReading(session, reading(120, "36"), r -> {});
        assertThat(session.getDistanceCoveredM()).isEqualByComparingTo("1200.00");
        assertThat(saved.stream().map(SessionReading::getSegmentNo).toList()).isSorted().contains(1, 2, 3);
        assertThat(SessionDistanceTracking.segments(session, saved)).allMatch(SessionDistanceTracking.Segment::recorded);
    }

    @Test
    void newSimulationMovesAcrossAllNineSegmentsAndReportsTheirLabels() {
        session.setSegmentCount(9);
        session.setTotalDistanceM(new BigDecimal("1000"));
        for (int i = 0; i < 37; i++) service.addReading(session, reading(120, "10"), r -> {});
        assertThat(saved.stream().map(SessionReading::getSegmentNo).toList())
                .isSorted().contains(1, 2, 3, 4, 5, 6, 7, 8, 9);
        assertThat(session.getDistanceCoveredM()).isEqualByComparingTo("1000");
        assertThat(SessionReadingView.toDto(saved.getFirst()).getSegmentLabel()).isEqualTo("1.1");
        assertThat(SessionReadingView.toDto(saved.getLast()).getSegmentLabel()).isEqualTo("3.3");
        assertThat(SessionDistanceTracking.segments(session, saved)).hasSize(9)
                .allMatch(SessionDistanceTracking.Segment::recorded);
    }

    @Test
    void pausedAndRecoverySamplesAreStationaryDespiteClientRunningSpeed() {
        for (int i = 0; i < 5; i++) service.addReading(session, reading(175, "30"), r -> {});
        BigDecimal pausedDistance = session.getDistanceCoveredM();
        service.addReading(session, reading(175, "90"), r -> {});
        assertThat(saved.getLast().getSpeedKmh()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(saved.getLast().getAlertReasonCodes()).doesNotContain("SPEED_HIGH");
        assertThat(session.getDistanceCoveredM()).isEqualByComparingTo(pausedDistance);
        service.addRecovery(session, recovery(150));
        assertThat(saved.getLast().getSpeedKmh()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(session.getDistanceCoveredM()).isEqualByComparingTo(pausedDistance);
    }

    @Test
    void recoveryBeforeTheFifthReadingLetsTheGroomContinue() {
        service.addReading(session, reading(175, "30"), r -> {});
        service.addRecovery(session, recovery(150));
        assertThat(session.getRecoveryState()).isEqualTo(SimulationRules.RECOVERED);
        assertThat(session.getRecoveryDurationSeconds()).isGreaterThanOrEqualTo(1);
        assertThatThrownBy(() -> service.addReading(session, reading(120, "30"), r -> {})).isInstanceOf(ConflictException.class);

        service.resumeTraining(session);
        assertThat(session.getRecoveryState()).isNull();
        assertThat(session.getConsecutiveExceedCount()).isZero();
    }

    @Test
    void unsafeReadingAfterRecoveryInvalidatesRecoveredStateAndBlocksResume() {
        service.addReading(session, reading(175, "30"), r -> {});
        service.addRecovery(session, recovery(150));
        assertThat(session.getRecoveryState()).isEqualTo(SimulationRules.RECOVERED);

        service.addRecovery(session, recovery(175));

        assertThat(session.getRecoveryState()).isEqualTo(SimulationRules.RECOVERING);
        assertThat(session.getRecoveryDurationSeconds()).isNull();
        assertThatThrownBy(() -> service.resumeTraining(session)).isInstanceOf(IllegalArgumentException.class);
        service.addRecovery(session, recovery(150));
        assertThatCode(() -> service.resumeTraining(session)).doesNotThrowAnyException();
    }

    @Test
    void manualReadingsDefaultToFalseForFilteredSegmentUniqueness() {
        assertThat(SessionReading.builder().readingPhase(SessionReading.PHASE_SESSION).build().getSimulated()).isFalse();
    }

    @Test
    void recoveryRangeIncludesFiveBelowTheLowerThreshold() {
        service.addReading(session, reading(175, "30"), r -> {});
        service.addRecovery(session, recovery(54));
        assertThat(session.getRecoveryState()).isEqualTo(SimulationRules.RECOVERING);
        service.addRecovery(session, recovery(55));
        assertThat(session.getRecoveryState()).isEqualTo(SimulationRules.RECOVERED);
    }

    @Test
    void afterAnAlertTheGroomWaitsAndTheTrainerMustAcknowledgeBeforeDeciding() {
        for (int i = 0; i < 5; i++) service.addReading(session, reading(175, "30"), r -> {});
        service.addRecovery(session, recovery(150));
        session.setStatus("IN_PROGRESS");
        assertThatThrownBy(() -> service.resumeTraining(session)).isInstanceOf(ConflictException.class);
        session.setStatus("PAUSED_PENDING_TRAINER");

        assertThatThrownBy(() -> service.settleForTrainerDecision(session)).isInstanceOf(ConflictException.class);
        service.acknowledge(session, User.builder().userId(5).fullName("HLV").build());
        assertThat(alerts).allMatch(a -> TrainingAlert.ACKNOWLEDGED.equals(a.getStatus()));
        assertThatThrownBy(() -> service.acknowledge(session, null)).isInstanceOf(IllegalArgumentException.class);

        service.settleForTrainerDecision(session);
        assertThat(alerts).allMatch(a -> TrainingAlert.RESOLVED.equals(a.getStatus()));
        assertThat(session.getConsecutiveExceedCount()).isZero();
        assertThat(session.getRecoveryState()).isNull();
    }

    @Test
    void trainerReasonNeedsFiveToFiveHundredCharactersForSimulatedSessions() {
        session.setSimulated(true);
        assertThatThrownBy(() -> HeartRateSimulationService.validateTrainerReason(session, "Ok")).isInstanceOf(IllegalArgumentException.class);
        assertThatCode(() -> HeartRateSimulationService.validateTrainerReason(session, "Giảm tốc độ")).doesNotThrowAnyException();
    }

    @Test
    void finishingIsBlockedWhilePausedOrRecoveringAndNeedsAReading() {
        session.setSimulated(true);
        assertThatThrownBy(() -> service.assertCompletable(session, List.of())).isInstanceOf(IllegalArgumentException.class);
        session.setRecoveryState(SimulationRules.RECOVERING);
        assertThatThrownBy(() -> service.assertCompletable(session, List.of())).isInstanceOf(ConflictException.class);
    }

    @Test
    void viewFillsDeadlineOverdueAndSummary() {
        for (int i = 0; i < 5; i++) service.addReading(session, reading(170 + i, "30"), r -> {});
        session.setPausedAt(LocalDateTime.now().minusMinutes(11));
        var view = new SimulationView(alertRepository, adjustments);
        when(alertRepository.findBySession_SessionIdInOrderByAlertIdAsc(List.of(24))).thenReturn(alerts);
        TrainingSessionDTO dto = new TrainingSessionDTO();
        view.load(List.of(session)).fill(dto, session, saved);
        assertThat(dto.getSimulated()).isTrue();
        assertThat(dto.getTrainerOverdue()).isTrue();
        assertThat(dto.getTrainerDeadline()).isEqualTo(session.getPausedAt().plusMinutes(10));
        assertThat(dto.getAlerts()).hasSize(1);
        assertThat(dto.getSummary()).isNull();

        session.setStatus("COMPLETED");
        view.load(List.of(session)).fill(dto, session, saved);
        assertThat(dto.getSummary().avgHeartRate()).isEqualTo(172);
        assertThat(dto.getSummary().maxHeartRate()).isEqualTo(174);
        assertThat(dto.getSummary().alertCount()).isEqualTo(1);
        assertThat(dto.getTrainerDeadline()).isNull();
    }
}
