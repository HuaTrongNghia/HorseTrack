package com.horsetrack.equinecare.modules.medical.dto;

public record IncidentRoutingDTO(Integer horseId, String recipientRole, Integer trainingSessionId, String submitLabel,
                                 Integer bpmAtIncident, java.math.BigDecimal speedAtIncident,
                                 Integer minHeartRate, Integer maxHeartRate) {
    public IncidentRoutingDTO(Integer horseId, String recipientRole, Integer trainingSessionId, String submitLabel) {
        this(horseId, recipientRole, trainingSessionId, submitLabel, null, null, null, null);
    }
}
