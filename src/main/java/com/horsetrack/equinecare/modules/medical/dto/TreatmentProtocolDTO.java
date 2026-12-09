package com.horsetrack.equinecare.modules.medical.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TreatmentProtocolDTO {
    private Integer protocolId;
    private String protocolCode;
    private Integer horseId;
    private String horseName;
    private Integer vetId;
    private String vetName;
    private Integer caseId;
    private Integer recordId;
    private Integer versionNo;
    private Integer replacesProtocolId;   // Phiên bản trước
    private String replacesProtocolCode;
    private Integer replacedByProtocolId; // Phiên bản sau (nếu đã bị thay thế)
    private String replacedByProtocolCode;
    private String diagnosis;
    private String state;
    private String paymentGate;
    private Boolean medicalFrozen;
    private LocalDate requiredBy;
    private Boolean isDelayed;
    private Boolean trainingLocked;
    private LocalDate waitEta;
    private String waitNote;
    private String note;
    private String outcome;
    private LocalDateTime createdAt;
    private LocalDateTime confirmedAt;
    private LocalDateTime closedAt;
    private BigDecimal totalCost;
    private Boolean emergency;            // Cấp cứu (ngựa EMERGENCY hoặc ca CRITICAL): không chờ thanh toán mới cấp phát (BR_17)
    private Boolean pendingSupplement;    // Đang điều trị và có thuốc bổ sung chờ kho cấp
    private Integer awaitingPaymentPhaseNo;      // Đang chờ thanh toán (ON_HOLD_PAYMENT): giai đoạn nào (1 lúc mới cấp thuốc, 2+ sau khi kết thúc giai đoạn trước)
    private String awaitingPaymentPhaseName;
    private String awaitingPaymentInvoiceCode;   // Hóa đơn chủ ngựa cần trả để tiếp tục
    private List<Phase> phases;           // Chỉ có ở API chi tiết
    private List<PhaseProgress> phaseProgress; // Trạng thái từng giai đoạn (giai đoạn nào đang làm, kết thúc / bắt đầu được không) - chỉ có ở API chi tiết
    private List<StockAnswer> stockAnswer; // Kết quả kiểm kho của kho (chỉ có ở API chi tiết)
    private List<Note> progressNotes;     // Chỉ có ở API chi tiết

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class PhaseProgress {
        private Integer phaseNo;
        // COMPLETED: đã hoàn thành; IN_PROGRESS: đang thực hiện; READY_TO_START: đã thanh toán, chờ bác sĩ bắt đầu;
        // WAITING_PAYMENT: chưa thanh toán; STOPPED: phác đồ đã đóng khi chưa làm giai đoạn này
        private String status;
        private Boolean canFinish;        // Kết thúc được ngay (PUT .../phases/{phaseNo}/finish-early hoặc /complete)
        private String finishBlockedReason; // Đang thực hiện nhưng chưa kết thúc được: lý do (chưa cấp thuốc / chưa thanh toán)
        private Boolean canStart;         // Bắt đầu được ngay (PUT .../phases/{phaseNo}/start-early)
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Phase {
        private Integer phaseId;
        private Integer phaseNo;
        private String phaseName;
        private LocalDate startDate;
        private Integer durationDays;
        private String goal;
        // Hóa đơn của giai đoạn. Giai đoạn sau chỉ thanh toán được khi giai đoạn trước đã hoàn thành lâm sàng.
        private Integer invoiceId;
        private String invoiceCode;
        private String invoiceStatus;
        private List<Item> items;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Item {
        private Integer protocolItemId;
        private Integer itemId;
        private String itemCode;
        private String itemName;
        private String unit;
        private Double quantity;
        private BigDecimal unitPrice;
        private BigDecimal lineTotal;
        private String dosage;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StockAnswer {
        private Integer holdId;
        private Integer itemId;
        private String itemName;
        private String unit;
        private Double qtyNeeded;
        private Double qtyAvailable;
        private Double qtyHeld;
        private Double qtyShort;
        private LocalDate eta;
        private Integer purchaseOrderId;
        private String status;       // HELD, SHORT, RELEASED, ISSUED
        private String checkedByName;
        private LocalDateTime checkedAt;
        private LocalDateTime issuedAt;      // chỉ có khi status = ISSUED
        private String issuedByName;
        private List<String> issuedLots;     // ví dụ ["LOT-01 x 2 (HSD 30/06/2027)", "Không ghi lô x 1"]
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Note {
        private Integer noteId;
        private String writtenByName;
        private LocalDateTime writtenAt;
        private String content;
    }
}
