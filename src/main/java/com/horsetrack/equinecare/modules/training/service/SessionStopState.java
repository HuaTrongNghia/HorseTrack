package com.horsetrack.equinecare.modules.training.service;

import com.horsetrack.equinecare.common.exception.ConflictException;
import com.horsetrack.equinecare.modules.training.entity.TrainingSession;

public final class SessionStopState {
    private SessionStopState() {}

    public static void assertTrainerCanDecide(TrainingSession session) {
        if ("GROOM".equals(session.getStoppedBy())) {
            throw new ConflictException("Phiên đã được Mã phu dừng và gửi bác sĩ (ca "
                    + session.getStopCaseCode() + ").");
        }
    }
}
