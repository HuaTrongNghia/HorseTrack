package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.modules.training.entity.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Distance snapshots keep completed segments unchanged when a trainer changes the remaining work. */
public final class SessionDistanceTracking {
    private SessionDistanceTracking() {}
    public record Segment(int segmentNo, BigDecimal fromM, BigDecimal toM, boolean recorded) {}
    private static List<SessionReading> recorded(List<SessionReading> readings) {
        return (readings == null ? List.<SessionReading>of() : readings).stream()
                .filter(r -> SessionReading.PHASE_SESSION.equals(r.getReadingPhase()) && r.getSegmentNo() != null)
                .sorted(Comparator.comparing(SessionReading::getSegmentNo)).toList();
    }

    public static void initialize(TrainingSession session) {
        TrainingPlan plan = session.getTrainingPlan();
        var phase = plan == null || session.getSessionDate() == null ? java.util.Optional.<TrainingPlanPhase>empty()
                : TrainingPlanPhases.phaseOn(plan, session.getSessionDate().toLocalDate());
        BigDecimal distance = phase.map(TrainingPlanPhase::getDistanceM)
                .orElseThrow(() -> new IllegalArgumentException("Giáo án cần có quãng đường trước khi bắt đầu phiên tập."));
        validateDistance(distance);
        session.setTotalDistanceM(distance.setScale(2, RoundingMode.HALF_UP));
        session.setTargetSpeedKmh(phase.map(TrainingPlanPhase::getTargetSpeedKmh).orElse(null));
    }

    public static List<Segment> segments(TrainingSession session, List<SessionReading> readings) {
        if (SimulationRules.isSimulated(session)) return SimulationRules.segments(session);
        if (session.getTotalDistanceM() == null) return List.of();
        List<SessionReading> done = recorded(readings);
        List<Segment> result = new ArrayList<>();
        BigDecimal covered = BigDecimal.ZERO.setScale(2);
        for (SessionReading r : done) {
            if (r.getSegmentNo() != result.size() + 1 || r.getSegmentStartM() == null || r.getSegmentEndM() == null
                    || r.getSegmentStartM().compareTo(covered) != 0 || r.getSegmentEndM().compareTo(covered) <= 0) {
                throw new IllegalArgumentException("Dữ liệu đoạn đường không liên tục.");
            }
            result.add(new Segment(r.getSegmentNo(), r.getSegmentStartM(), r.getSegmentEndM(), true));
            covered = r.getSegmentEndM();
        }
        int remaining = 3 - result.size();
        if (remaining < 0 || covered.compareTo(session.getTotalDistanceM()) > 0) {
            throw new IllegalArgumentException("Quãng đường đã ghi vượt tổng quãng đường của phiên.");
        }
        BigDecimal origin = covered;
        BigDecimal left = session.getTotalDistanceM().subtract(origin);
        for (int i = 1; i <= remaining; i++) {
            BigDecimal end = i == remaining ? session.getTotalDistanceM()
                    : origin.add(left.multiply(BigDecimal.valueOf(i)).divide(BigDecimal.valueOf(remaining), 2, RoundingMode.HALF_UP));
            if (end.compareTo(covered) <= 0) throw new IllegalArgumentException("Quãng đường còn lại không đủ để chia các đoạn.");
            result.add(new Segment(result.size() + 1, covered, end, false));
            covered = end;
        }
        return List.copyOf(result);
    }

    public static Segment next(TrainingSession session, List<SessionReading> readings, Integer number) {
        int expected = recorded(readings).size() + 1;
        if (number == null || number < 1 || number > 3 || number != expected) {
            throw new IllegalArgumentException("Nhập đúng đoạn tiếp theo (1–3), không lặp hoặc bỏ qua đoạn.");
        }
        return segments(session, readings).get(number - 1);
    }

    private static void validateDistance(BigDecimal distance) {
        if (distance == null || distance.compareTo(new BigDecimal("0.03")) < 0
                || distance.compareTo(new BigDecimal("20000")) > 0) {
            throw new IllegalArgumentException("Quãng đường từ 0,03 đến 20000 m để chia ba đoạn.");
        }
    }

    public static void adjustDistance(TrainingSession session, List<SessionReading> readings, BigDecimal distance) {
        validateDistance(distance);
        if (SimulationRules.isSimulated(session)) {
            if (distance.compareTo(SimulationRules.covered(session)) <= 0) {
                throw new IllegalArgumentException("Quãng đường mới phải lớn hơn phần đã tập (" + SimulationRules.covered(session).stripTrailingZeros().toPlainString() + " m).");
            }
            session.setTotalDistanceM(distance.setScale(2, RoundingMode.HALF_UP));
            return;
        }
        var done = recorded(readings);
        if (done.size() >= 3) throw new IllegalArgumentException("Đã ghi đủ ba đoạn, không thay đổi quãng đường phiên này.");
        BigDecimal covered = done.isEmpty() ? BigDecimal.ZERO : done.getLast().getSegmentEndM();
        if (distance.subtract(covered).compareTo(new BigDecimal("0.01").multiply(BigDecimal.valueOf(3 - done.size()))) < 0) {
            throw new IllegalArgumentException("Quãng đường mới phải lớn hơn phần đã tập và đủ chia các đoạn còn lại.");
        }
        session.setTotalDistanceM(distance.setScale(2, RoundingMode.HALF_UP));
    }

    public static void assertCompletable(TrainingSession session, List<SessionReading> readings) {
        if (session.getTotalDistanceM() == null || SimulationRules.isSimulated(session)) return;
        if (!"IN_PROGRESS".equalsIgnoreCase(session.getStatus()) || recorded(readings).size() != 3) {
            throw new IllegalArgumentException("Chỉ hoàn thành khi đủ ba đoạn và phiên không đang chờ quyết định của HLV.");
        }
        var all = segments(session, readings);
        if (all.getLast().toM().compareTo(session.getTotalDistanceM()) != 0) {
            throw new IllegalArgumentException("Chưa hoàn tất tổng quãng đường của phiên.");
        }
    }
}
