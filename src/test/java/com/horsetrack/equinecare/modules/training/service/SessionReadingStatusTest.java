package com.horsetrack.equinecare.modules.training.service;
import com.horsetrack.equinecare.modules.training.entity.*;
import com.horsetrack.equinecare.modules.training.repository.SessionReadingRepository;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SessionReadingStatusTest {
    SessionReadingView view = new SessionReadingView(mock(SessionReadingRepository.class));
    TrainingSession session = TrainingSession.builder().maxHeartRate(180).maxSpeedKmh(new BigDecimal("60")).build();
    SessionReading reading(long id, String phase, int hr) {
        return SessionReading.builder().readingId(id).readingPhase(phase).heartRateBpm(hr)
                .recordedAt(LocalDateTime.of(2026,12,3,10,0)).speedKmh(BigDecimal.TEN)
                .thresholdExceeded(hr>180).build();
    }
    @Test void laterThresholdCrossingOverridesRecoveryEvenInSameSecond() {
        var first = reading(1,"SESSION",190);
        var recovery = reading(2,"RECOVERY",100);
        var again = reading(3,"SESSION",195);
        assertThat(view.monitoringStatus(session,List.of(again,recovery,first))).isEqualTo("EXCEEDED");
        assertThat(view.monitoringStatus(session,List.of(first,recovery))).isEqualTo("RECOVERED");
    }
    @Test void storedThresholdDecisionSurvivesLaterPlanChanges() {
        session.setMaxHeartRate(200);
        assertThat(view.monitoringStatus(session,List.of(reading(1,"SESSION",190)))).isEqualTo("EXCEEDED");
    }
    @Test void historicalReadingsWithoutSnapshotsUseOnlyUpperHeartRateAndSpeed() {
        session.setMinHeartRate(130);
        var historical = reading(1, "SESSION", 54);
        historical.setThresholdExceeded(null);

        assertThat(view.monitoringStatus(session, List.of(historical))).isEqualTo("NORMAL");
        assertThat(SessionReadingView.toDto(historical).getAlertReasons()).isNull();
        historical.setSpeedKmh(BigDecimal.valueOf(61));
        assertThat(view.monitoringStatus(session, List.of(historical))).isEqualTo("EXCEEDED");
    }

    @Test void storedLowAlertSurvivesLaterRangeChanges() {
        var saved = reading(1, "RECOVERY", 54);
        saved.setMinHeartRate(60);
        saved.setMaxHeartRate(180);
        saved.setAlertReasonCodes("HEART_RATE_LOW");
        saved.setThresholdExceeded(true);
        session.setMinHeartRate(40);

        assertThat(view.monitoringStatus(session, List.of(saved))).isEqualTo("EXCEEDED");
        assertThat(SessionReadingView.toDto(saved).getAlertReasons()).containsExactly("HEART_RATE_LOW");
    }
    @Test void laterSubmittedLegacyExceedanceOverridesRecoveryWithLaterMeasurementTime() {
        var recovery = reading(2,"RECOVERY",100);
        recovery.setRecordedAt(LocalDateTime.of(2026,12,3,10,30));
        var exceeded = reading(3,"SESSION",195);
        exceeded.setRecordedAt(LocalDateTime.of(2026,12,3,10,20));
        assertThat(view.monitoringStatus(session,List.of(exceeded,recovery))).isEqualTo("EXCEEDED");
    }
    @Test void normalAndEmptyReadingsAreNotRecovery() {
        assertThat(view.monitoringStatus(session,List.of())).isEqualTo("NO_READINGS");
        assertThat(view.monitoringStatus(session,List.of(reading(1,"SESSION",120)))).isEqualTo("NORMAL");
    }
}
