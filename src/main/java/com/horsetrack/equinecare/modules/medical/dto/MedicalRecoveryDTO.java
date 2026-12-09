package com.horsetrack.equinecare.modules.medical.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record MedicalRecoveryDTO(Integer horseId, Integer caseId, String caseCode,
        LocalDateTime clinicallyRecoveredAt, boolean trainingLocked, String clearanceStatus,
        String outcome, BigDecimal totalBilled, BigDecimal totalPaid, BigDecimal totalOutstanding,
        List<TreatmentProtocolDTO> protocols, List<InvoiceSummary> invoices) {
    public record InvoiceSummary(Integer invoiceId, String invoiceCode, String status,
            BigDecimal billed, BigDecimal paid, BigDecimal outstanding) {}
}
