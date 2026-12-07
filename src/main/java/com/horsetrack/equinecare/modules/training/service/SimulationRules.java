package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.modules.training.dto.SimulationSummaryDTO;
import com.horsetrack.equinecare.modules.training.entity.SessionReading;
import com.horsetrack.equinecare.modules.training.entity.TrainingSession;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** Distance segments, movement and summary for simulated sessions. */
public final class SimulationRules {
    public static final int ALERT_EVERY = 5;
    public static final String RECOVERING = "RECOVERING";
    public static final String RECOVERED = "RECOVERED";
    private static final BigDecimal KMH_TO_MS = new BigDecimal("3.6");

    private SimulationRules() {}

    public static boolean isSimulated(TrainingSession session) {
        return Boolean.TRUE.equals(session.getSimulated());
    }

    public static BigDecimal covered(TrainingSession session) {
        return session.getDistanceCoveredM() == null ? BigDecimal.ZERO.setScale(2) : session.getDistanceCoveredM();
    }

    public static SessionDistanceTracking.Segment bounds(TrainingSession session, int segmentNo, BigDecimal covered) {
        BigDecimal total = session.getTotalDistanceM();
        int count = SessionDistanceTracking.segmentCount(session);
        BigDecimal from = segmentNo == 1 ? BigDecimal.ZERO.setScale(2)
                : total.multiply(BigDecimal.valueOf(segmentNo - 1)).divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
        BigDecimal to = segmentNo == count ? total.setScale(2, RoundingMode.HALF_UP)
                : total.multiply(BigDecimal.valueOf(segmentNo)).divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
        return SessionDistanceTracking.segment(session, segmentNo, from, to, covered.compareTo(to) >= 0);
    }

    public static List<SessionDistanceTracking.Segment> segments(TrainingSession session) {
        BigDecimal total = session.getTotalDistanceM();
        if (total == null) return List.of();
        List<SessionDistanceTracking.Segment> result = new ArrayList<>();
        for (int i = 1; i <= SessionDistanceTracking.segmentCount(session); i++) result.add(bounds(session, i, covered(session)));
        return List.copyOf(result);
    }

    public static int segmentNoAt(TrainingSession session, BigDecimal covered) {
        int count = SessionDistanceTracking.segmentCount(session);
        for (int i = 1; i <= count; i++) {
            if (covered.compareTo(bounds(session, i, covered).toM()) < 0) return i;
        }
        return count;
    }

    public static BigDecimal advance(BigDecimal total, BigDecimal before, BigDecimal speedKmh, int tickSeconds) {
        BigDecimal next = before.add(speedKmh.multiply(BigDecimal.valueOf(tickSeconds)).divide(KMH_TO_MS, 2, RoundingMode.HALF_UP));
        return next.min(total).setScale(2, RoundingMode.HALF_UP);
    }

    public static SimulationSummaryDTO summary(TrainingSession session, List<SessionReading> readings, int alertCount, int adjustmentCount) {
        List<SessionReading> list = (readings == null ? List.<SessionReading>of() : readings).stream()
                .filter(r -> SessionReading.PHASE_SESSION.equals(r.getReadingPhase())).toList();
        int maxHr = list.stream().mapToInt(SessionReading::getHeartRateBpm).max().orElse(0);
        int avgHr = (int) Math.round(list.stream().mapToInt(SessionReading::getHeartRateBpm).average().orElse(0));
        BigDecimal maxSpeed = list.stream().map(SessionReading::getSpeedKmh).max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
        BigDecimal avgSpeed = list.isEmpty() ? BigDecimal.ZERO
                : list.stream().map(SessionReading::getSpeedKmh).reduce(BigDecimal.ZERO, BigDecimal::add)
                        .divide(BigDecimal.valueOf(list.size()), 1, RoundingMode.HALF_UP);
        return new SimulationSummaryDTO(avgHr, maxHr, avgSpeed.stripTrailingZeros(), maxSpeed.stripTrailingZeros(),
                alertCount, session.getRecoveryDurationSeconds(), adjustmentCount, isSimulated(session));
    }
}
