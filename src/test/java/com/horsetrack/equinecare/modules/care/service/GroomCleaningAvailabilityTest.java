package com.horsetrack.equinecare.modules.care.service;

import com.horsetrack.equinecare.modules.training.repository.TrainingSessionRepository;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GroomCleaningAvailabilityTest {
    private final TrainingSessionRepository sessions = mock(TrainingSessionRepository.class);
    private final HorseScheduleGuard guard = new HorseScheduleGuard(sessions, null, null);

    @Test
    void blocksCleaningDuringRunningOrPausedTraining() {
        when(sessions.existsByAssignedTo_UserIdAndStatusIn(7,
                List.of("IN_PROGRESS", "PAUSED_PENDING_TRAINER"))).thenReturn(true);
        assertThatThrownBy(() -> guard.assertGroomCanClean(7))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("phiên tập");
    }

    @Test
    void allowsCleaningWithoutAnOngoingSession() {
        assertThatCode(() -> guard.assertGroomCanClean(7)).doesNotThrowAnyException();
        assertThat(guard.isGroomTraining(null)).isFalse();
    }
}
