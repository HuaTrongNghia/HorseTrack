package com.horsetrack.equinecare.modules.nutrition.controller;

import com.horsetrack.equinecare.common.base.ApiResponse;
import com.horsetrack.equinecare.modules.nutrition.dto.StallResponseDTO;
import com.horsetrack.equinecare.modules.nutrition.service.StallService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/stalls")
@RequiredArgsConstructor
public class StallController {

    private final StallService stallService;

    @DeleteMapping("/{id}")
    @org.springframework.security.access.prepost.PreAuthorize("hasAuthority('Club Manager')")
    @Operation(summary = "Xóa chuồng trống", description = "Dùng ID hoặc mã chuồng không thuần số. Giữ lịch sử chăm sóc.")
    public ResponseEntity<ApiResponse<Void>> deleteStall(@PathVariable String id) {
        stallService.deleteStall(id);
        return ResponseEntity.ok(ApiResponse.ok("Đã xóa chuồng thành công", null));
    }

    // BR_F4_08: Chỉ Quản lý CLB được tạo chuồng.
    @PostMapping
    @org.springframework.security.access.prepost.PreAuthorize("hasAuthority('Club Manager')")
    @Operation(summary = "Tạo chuồng", description = "Quản lý CLB tạo chuồng trống, trạng thái CLEAN, sức chứa 1 ngựa.")
    public ResponseEntity<ApiResponse<StallResponseDTO>> createStall(
            @jakarta.validation.Valid @RequestBody com.horsetrack.equinecare.modules.nutrition.dto.StallCreateRequestDTO request) {
        return ResponseEntity.status(org.springframework.http.HttpStatus.CREATED)
                .body(ApiResponse.ok("Đã tạo chuồng thành công", stallService.createStall(request)));
    }

    /**
     * API 1: Lấy danh sách sơ đồ chuồng trại (Stall Map)
     * Quyền: Bất kỳ Role nhân viên nào đã đăng nhập.
     */
    @GetMapping
    @Operation(summary = "Sơ đồ chuồng trại", description = "Danh sách chuồng, ngựa đang ở và trạng thái vệ sinh.")
    public ResponseEntity<ApiResponse<List<StallResponseDTO>>> getStallMap() {
        List<StallResponseDTO> response = stallService.getStallMap();
        return ResponseEntity.ok(ApiResponse.ok("Lấy sơ đồ chuồng trại thành công", response));
    }

    // Groom (chuồng trong khu mình) hoặc Club Manager đổi trạng thái chuồng: CLEAN / NEEDS_CLEANING / MAINTENANCE
    @PutMapping("/{id}/clean-status")
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyAuthority('Groom', 'Club Manager')")
    @Operation(summary = "Cập nhật trạng thái chuồng", description = "CLEAN, NEEDS_CLEANING hoặc MAINTENANCE. Groom chỉ sửa chuồng trong khu mình phụ trách.")
    public ResponseEntity<ApiResponse<StallResponseDTO>> updateCleanStatus(@PathVariable Integer id,
            @jakarta.validation.Valid @RequestBody com.horsetrack.equinecare.modules.nutrition.dto.StallCleanStatusDTO request) {
        return ResponseEntity.ok(ApiResponse.ok("Đã cập nhật trạng thái chuồng", stallService.updateCleanStatus(id, request)));
    }
}
