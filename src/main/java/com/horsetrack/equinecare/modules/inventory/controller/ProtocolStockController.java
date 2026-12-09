package com.horsetrack.equinecare.modules.inventory.controller;

import com.horsetrack.equinecare.common.base.ApiResponse;
import com.horsetrack.equinecare.modules.inventory.dto.StockCheckRequestDTO;
import com.horsetrack.equinecare.modules.inventory.service.ProtocolStockService;
import com.horsetrack.equinecare.modules.medical.dto.TreatmentProtocolDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory/protocols")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('Warehouse Manager')")
@Tag(name = "Inventory - Protocol Medicines (Warehouse Manager)", description = "Kiểm kho, giữ hàng và cấp thuốc cho phác đồ điều trị (BR_07). Kho không có quyền quyết định điều trị.")
public class ProtocolStockController {

    private final ProtocolStockService protocolStockService;

    @GetMapping
    @Operation(summary = "Phác đồ chờ kho xử lý", description = "Mặc định trả mọi trạng thái của màn hình kho (chờ kiểm tồn, đủ / thiếu hàng, chờ hàng, VET_CONFIRMED chờ cấp phát, IN_TREATMENT đã cấp phát, ON_HOLD_PAYMENT, COMPLETED, SUPERSEDED, CANCELLED). state lọc một hoặc nhiều trạng thái, cách nhau dấu phẩy.")
    public ResponseEntity<ApiResponse<List<TreatmentProtocolDTO>>> getQueue(@RequestParam(required = false) String state) {
        return ResponseEntity.ok(ApiResponse.ok("Lấy danh sách phác đồ chờ kho thành công", protocolStockService.getQueue(state)));
    }

    @GetMapping("/{protocolId}")
    @Operation(summary = "Chi tiết thuốc của phác đồ", description = "Thuốc theo giai đoạn và kết quả kiểm kho gần nhất.")
    public ResponseEntity<ApiResponse<TreatmentProtocolDTO>> getDetail(@PathVariable Integer protocolId) {
        return ResponseEntity.ok(ApiResponse.ok("Lấy chi tiết phác đồ thành công", protocolStockService.getDetail(protocolId)));
    }

    @PutMapping("/{protocolId}/stock-check")
    @Operation(summary = "Kiểm kho cho phác đồ",
            description = "Kiểm vật tư toàn bộ giai đoạn theo ngày bắt đầu phác đồ. Tồn kho thực và phần chưa nhận của đơn mua được xác minh về kịp thì duyệt STOCK_AVAILABLE và lập hóa đơn giai đoạn hiện tại. Thiếu hoặc về trễ: REQUIRES_VET_REVIEW để bác sĩ sửa đơn thuốc. Hàng chưa nhập vẫn là SHORT, không được cấp phát.")
    public ResponseEntity<ApiResponse<TreatmentProtocolDTO>> checkStock(@PathVariable Integer protocolId,
                                                                        @Valid @RequestBody(required = false) StockCheckRequestDTO request) {
        return ResponseEntity.ok(ApiResponse.ok("Đã kiểm kho cho phác đồ", protocolStockService.checkStock(protocolId, request)));
    }

    // Lịch sử cấp phát thuốc theo phác đồ (I1): thời điểm, người cấp, số lô, hạn dùng, số lượng
    @GetMapping("/{protocolId}/dispensing")
    @PreAuthorize("hasAnyAuthority('Warehouse Manager', 'Veterinarian', 'Club Manager')")
    @Operation(summary = "Lịch sử cấp phát thuốc", description = "Thời điểm, người cấp, số lô, hạn dùng và số lượng. Thủ kho, bác sĩ hoặc Club Manager.")
    public ResponseEntity<ApiResponse<java.util.List<com.horsetrack.equinecare.modules.inventory.service.DispensingHistory.Record>>> dispensing(@PathVariable Integer protocolId) {
        return ResponseEntity.ok(ApiResponse.ok("Lấy lịch sử cấp phát thành công", protocolStockService.dispensingHistory(protocolId)));
    }

    @PutMapping("/{protocolId}/supplements/review")
    @Operation(summary = "Duyệt thuốc bổ sung", description = "Bác sĩ yêu cầu thêm thuốc khi đang điều trị. Kho giữ hàng nếu đủ và lập hóa đơn; nếu thiếu thì ghi thiếu để đặt hàng.")
    public ResponseEntity<ApiResponse<TreatmentProtocolDTO>> reviewSupplements(@PathVariable Integer protocolId) {
        return ResponseEntity.ok(ApiResponse.ok("Đã duyệt thuốc bổ sung", protocolStockService.reviewSupplements(protocolId)));
    }

    @PutMapping("/{protocolId}/dispense")
    @Operation(summary = "Cấp thuốc", description = "Sau kho duyệt, chỉ cấp giai đoạn đủ điều kiện theo thứ tự và thanh toán (ca cấp cứu bỏ qua thanh toán). Bắt buộc giữ đủ hàng thực nhận. Gửi phaseNos của giai đoạn hiện tại; bỏ trống khi đang điều trị là cấp thuốc bổ sung như luồng cũ.")
    public ResponseEntity<ApiResponse<TreatmentProtocolDTO>> dispense(@PathVariable Integer protocolId,
            @RequestBody(required = false) com.horsetrack.equinecare.modules.inventory.dto.DispenseRequestDTO request) {
        java.util.List<Integer> phaseNos = request == null ? null : request.getPhaseNos();
        return ResponseEntity.ok(ApiResponse.ok("Đã cấp thuốc cho phác đồ", protocolStockService.dispense(protocolId, phaseNos)));
    }
}
