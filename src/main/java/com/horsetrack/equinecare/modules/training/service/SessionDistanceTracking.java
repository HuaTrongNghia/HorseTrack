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
    public record Segment(int segmentNo, BigDecimal fromM, BigDecimal toM, boolean recorded,
                          int stageNo, Integer subsegmentNo, String label) {}

    public static int segmentCount(TrainingSession session) {
        return session.getSegmentCount() == null ? 3 : session.getSegmentCount();
    }

    public static Segment segment(TrainingSession session, int number, BigDecimal from, BigDecimal to, boolean recorded) {
        boolean subdivided = segmentCount(session) == 9;
        int stage = subdivided ? (number - 1) / 3 + 1 : number;
        Integer subsegment = subdivided ? (number - 1) % 3 + 1 : null;
        return new Segment(number, from, to, recorded, stage, subsegment,
                subdivided ? stage + "." + subsegment : Integer.toString(number));
    }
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
        // BR_F2.2_10: Phiên mới chia 9 đoạn, phiên cũ dùng số đoạn đã lưu.
        validateDistance(distance, 9);
        session.setSegmentCount(9);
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
            result.add(segment(session, r.getSegmentNo(), r.getSegmentStartM(), r.getSegmentEndM(), true));
            covered = r.getSegmentEndM();
        }
        int remaining = segmentCount(session) - result.size();
        if (remaining < 0 || covered.compareTo(session.getTotalDistanceM()) > 0) {
            throw new IllegalArgumentException("Quãng đường đã ghi vượt tổng quãng đường của phiên.");
        }
        BigDecimal origin = covered;
        BigDecimal left = session.getTotalDistanceM().subtract(origin);
        int count = segmentCount(session);
        boolean originalBounds = origin.compareTo(session.getTotalDistanceM().multiply(BigDecimal.valueOf(result.size()))
                .divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP)) == 0;
        for (int i = 1; i <= remaining; i++) {
            BigDecimal end = i == remaining ? session.getTotalDistanceM()
                    : originalBounds ? session.getTotalDistanceM().multiply(BigDecimal.valueOf(result.size() + 1))
                            .divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP)
                    : origin.add(left.multiply(BigDecimal.valueOf(i)).divide(BigDecimal.valueOf(remaining), 2, RoundingMode.HALF_UP));
            if (end.compareTo(covered) <= 0) throw new IllegalArgumentException("Quãng đường còn lại không đủ để chia các đoạn.");
            result.add(segment(session, result.size() + 1, covered, end, false));
            covered = end;
        }
        return List.copyOf(result);
    }

    public static Segment next(TrainingSession session, List<SessionReading> readings, Integer number) {
        // BR_F2.2_10: Chỉ nhận đoạn kế tiếp, không nhập trùng hoặc bỏ đoạn.
        int expected = recorded(readings).size() + 1;
        if (number == null || number < 1 || number > segmentCount(session) || number != expected) {
            throw new IllegalArgumentException("Nhập đúng đoạn tiếp theo (1–" + segmentCount(session) + "), không lặp hoặc bỏ qua đoạn.");
        }
        return segments(session, readings).get(number - 1);
    }

    private static void validateDistance(BigDecimal distance, int count) {
        if (distance == null || distance.compareTo(new BigDecimal("0.01").multiply(BigDecimal.valueOf(count))) < 0
                || distance.compareTo(new BigDecimal("20000")) > 0) {
            throw new IllegalArgumentException("Quãng đường phải đủ chia " + count + " đoạn và không vượt 20000 m.");
        }
    }

    public static void adjustDistance(TrainingSession session, List<SessionReading> readings, BigDecimal distance) {
        int count = segmentCount(session);
        validateDistance(distance, count);
        if (SimulationRules.isSimulated(session)) {
            if (distance.compareTo(SimulationRules.covered(session)) <= 0) {
                throw new IllegalArgumentException("Quãng đường mới phải lớn hơn phần đã tập (" + SimulationRules.covered(session).stripTrailingZeros().toPlainString() + " m).");
            }
            session.setTotalDistanceM(distance.setScale(2, RoundingMode.HALF_UP));
            return;
        }
        var done = recorded(readings);
        if (done.size() >= count) throw new IllegalArgumentException("Đã ghi đủ các đoạn, không thay đổi quãng đường phiên này.");
        BigDecimal covered = done.isEmpty() ? BigDecimal.ZERO : done.getLast().getSegmentEndM();
        if (distance.subtract(covered).compareTo(new BigDecimal("0.01").multiply(BigDecimal.valueOf(count - done.size()))) < 0) {
            throw new IllegalArgumentException("Quãng đường mới phải lớn hơn phần đã tập và đủ chia các đoạn còn lại.");
        }
        session.setTotalDistanceM(distance.setScale(2, RoundingMode.HALF_UP));
    }

    public static void assertCompletable(TrainingSession session, List<SessionReading> readings) {
        if (session.getTotalDistanceM() == null || SimulationRules.isSimulated(session)) return;
        // BR_F2.2_10: Chỉ hoàn tất khi phiên đang chạy, đủ số đoạn và đủ quãng đường.
        if (!"IN_PROGRESS".equalsIgnoreCase(session.getStatus()) || recorded(readings).size() != segmentCount(session)) {
            throw new IllegalArgumentException("Chỉ hoàn thành khi đủ " + segmentCount(session) + " đoạn và phiên không đang chờ quyết định của HLV.");
        }
        var all = segments(session, readings);
        if (all.getLast().toM().compareTo(session.getTotalDistanceM()) != 0) {
            throw new IllegalArgumentException("Chưa hoàn tất tổng quãng đường của phiên.");
        }
    }
}
