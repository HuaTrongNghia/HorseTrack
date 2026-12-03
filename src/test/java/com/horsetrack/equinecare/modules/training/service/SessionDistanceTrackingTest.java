package com.horsetrack.equinecare.modules.training.service;
import com.horsetrack.equinecare.modules.training.entity.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class SessionDistanceTrackingTest {
    TrainingSession session = TrainingSession.builder().status("IN_PROGRESS").totalDistanceM(new BigDecimal("1000")).build();
    SessionReading recorded(int n, String from, String to) {
        return SessionReading.builder().readingPhase("SESSION").segmentNo(n)
                .segmentStartM(new BigDecimal(from)).segmentEndM(new BigDecimal(to)).build();
    }
    @Test void threeSegmentsCoverRoundedDistanceExactly() {
        var segments = SessionDistanceTracking.segments(session, List.of());
        assertThat(segments).hasSize(3);
        assertThat(segments.get(0).toM()).isEqualByComparingTo("333.33");
        assertThat(segments.get(1).fromM()).isEqualByComparingTo("333.33");
        assertThat(segments.get(2).toM()).isEqualByComparingTo("1000");
    }
    @Test void changingDistancePreservesRecordedSegmentAndRedistributesRemainder() {
        session.setTotalDistanceM(new BigDecimal("1200"));
        var segments = SessionDistanceTracking.segments(session, List.of(recorded(1,"0","333.33")));
        assertThat(segments.get(0).toM()).isEqualByComparingTo("333.33");
        assertThat(segments.get(1).fromM()).isEqualByComparingTo("333.33");
        assertThat(segments.get(1).toM()).isEqualByComparingTo("766.67");
        assertThat(segments.get(2).toM()).isEqualByComparingTo("1200");
    }
    @Test void cannotShortenBelowDistanceAlreadyCovered() {
        var done = List.of(recorded(1,"0","333.33"));
        assertThatThrownBy(() -> SessionDistanceTracking.adjustDistance(session, done, new BigDecimal("300")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(session.getTotalDistanceM()).isEqualByComparingTo("1000");
    }
    @Test void preventsSkippingRepeatingOrAddingFourthSegment() {
        var done = List.of(recorded(1,"0","333.33"));
        assertThatThrownBy(() -> SessionDistanceTracking.next(session, done, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SessionDistanceTracking.next(session, done, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SessionDistanceTracking.next(session, done, 4)).isInstanceOf(IllegalArgumentException.class);
        assertThat(SessionDistanceTracking.next(session, done, 2).fromM()).isEqualByComparingTo("333.33");
    }
    @Test void completionRequiresThreeSegmentsAndNoPendingTrainerDecision() {
        var done = List.of(recorded(1,"0","333.33"),recorded(2,"333.33","666.67"),recorded(3,"666.67","1000"));
        assertThatCode(() -> SessionDistanceTracking.assertCompletable(session,done)).doesNotThrowAnyException();
        assertThatThrownBy(() -> SessionDistanceTracking.assertCompletable(session,done.subList(0,2))).isInstanceOf(IllegalArgumentException.class);
        session.setStatus("PAUSED_PENDING_TRAINER");
        assertThatThrownBy(() -> SessionDistanceTracking.assertCompletable(session,done)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void legacyReadingsAreNotRewrittenIntoSegments() {
        session.setTotalDistanceM(null);
        assertThat(SessionDistanceTracking.segments(session,List.of())).isEmpty();
        assertThatCode(() -> SessionDistanceTracking.assertCompletable(session,List.of())).doesNotThrowAnyException();
    }
    @Test void newSessionGetsDistanceAndSpeedSnapshotFromApplicablePhase() {
        var plan = TrainingPlan.builder().startDate(java.time.LocalDate.of(2026,12,3))
                .endDate(java.time.LocalDate.of(2026,12,10)).build();
        plan.getPhases().add(TrainingPlanPhase.builder().phaseNo(1).durationWeeks(2)
                .distanceM(new BigDecimal("900")).targetSpeedKmh(new BigDecimal("25")).build());
        session.setTrainingPlan(plan); session.setSessionDate(plan.getStartDate().atTime(8,0));
        SessionDistanceTracking.initialize(session);
        assertThat(session.getTotalDistanceM()).isEqualByComparingTo("900");
        assertThat(session.getTargetSpeedKmh()).isEqualByComparingTo("25");
    }
}
