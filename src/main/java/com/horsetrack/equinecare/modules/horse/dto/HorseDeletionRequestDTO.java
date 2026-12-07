package com.horsetrack.equinecare.modules.horse.dto;

import com.horsetrack.equinecare.modules.horse.entity.HorseDeletionRequest;
import java.time.LocalDateTime;

public record HorseDeletionRequestDTO(Integer requestId, Integer horseId, String horseName, Integer ownerId,
                                      String reason, String status, LocalDateTime requestedAt, Integer decidedBy,
                                      LocalDateTime decidedAt, String decisionNote) {
    public static HorseDeletionRequestDTO from(HorseDeletionRequest r) {
        return new HorseDeletionRequestDTO(r.getRequestId(), r.getHorseId(), r.getHorseName(), r.getOwnerId(),
                r.getReason(), r.getStatus(), r.getRequestedAt(), r.getDecidedBy(), r.getDecidedAt(), r.getDecisionNote());
    }
}
