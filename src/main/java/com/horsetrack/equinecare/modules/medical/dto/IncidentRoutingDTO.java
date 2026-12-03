package com.horsetrack.equinecare.modules.medical.dto;

public record IncidentRoutingDTO(Integer horseId, String recipientRole, Integer trainingSessionId, String submitLabel) {
}
