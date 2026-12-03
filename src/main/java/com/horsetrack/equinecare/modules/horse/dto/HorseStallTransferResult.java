package com.horsetrack.equinecare.modules.horse.dto;

public record HorseStallTransferResult(
        Integer horseId,
        Integer oldStallId,
        String oldStallCode,
        Integer newStallId,
        String newStallCode,
        Integer groomId,
        int transferredTaskCount) {
}
