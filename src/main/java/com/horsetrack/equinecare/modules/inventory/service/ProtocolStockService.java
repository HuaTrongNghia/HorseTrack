package com.horsetrack.equinecare.modules.inventory.service;

import com.horsetrack.equinecare.modules.inventory.dto.StockCheckRequestDTO;
import com.horsetrack.equinecare.modules.medical.dto.TreatmentProtocolDTO;

import java.util.List;

/** Phần việc của kho với phác đồ điều trị (SRS màn hình 73–74, BR_07). */
import com.horsetrack.equinecare.modules.medical.entity.TreatmentProtocol;

public interface ProtocolStockService {
    List<TreatmentProtocolDTO> getQueue(String state);
    TreatmentProtocolDTO getDetail(Integer protocolId);
    TreatmentProtocolDTO checkStock(Integer protocolId, StockCheckRequestDTO request);
    TreatmentProtocolDTO dispense(Integer protocolId, java.util.List<Integer> phaseNos);

    /** Kho duyệt thuốc bác sĩ bổ sung khi đang điều trị: đủ thì giữ hàng và lập hóa đơn, thiếu thì ghi thiếu để kho đặt hàng. */
    TreatmentProtocolDTO reviewSupplements(Integer protocolId);

    /**
     * Sau khi đơn nhập gắn với phác đồ được nhận: kiểm tồn lại.
     * Đủ hàng thì STOCK_AVAILABLE (đã giữ). Còn thiếu thì REQUIRES_VET_REVIEW để bác sĩ chờ tiếp hoặc đổi thuốc.
     */
    void recheckAfterReceipt(Integer protocolId);

    /** Reassess linked plans after a supplier changes an ETA or cancels an order. */
    void recheckIncomingOrder(Integer orderId);

    /** Acquire incoming-order and affected protocol locks before the receipt writes inventory. */
    void prepareReceipt(Integer orderId);

    /** Trả lại toàn bộ hàng đang giữ của phác đồ (dùng khi hủy hoặc tạo phiên bản mới). */
    void releaseHolds(Integer protocolId, String note);

    /** Lịch sử cấp phát thuốc của phác đồ: từng dòng xuất kho (thời điểm, người cấp, số lô, hạn dùng, số lượng) */
    List<com.horsetrack.equinecare.modules.inventory.service.DispensingHistory.Record> dispensingHistory(Integer protocolId);

    /**
     * Thuốc bổ sung khi phác đồ đang điều trị: giữ ngay phần đang có trong kho (HELD) hoặc ghi thiếu (SHORT);
     * kho cấp phần bổ sung bằng dispense khi phác đồ IN_TREATMENT.
     */
    com.horsetrack.equinecare.modules.inventory.entity.StockHold holdSupplement(TreatmentProtocol protocol,
            com.horsetrack.equinecare.modules.inventory.entity.InventoryItem item, double quantity, String note);
}
