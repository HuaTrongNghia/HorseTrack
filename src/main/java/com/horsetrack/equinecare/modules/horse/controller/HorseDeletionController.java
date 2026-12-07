package com.horsetrack.equinecare.modules.horse.controller;

import com.horsetrack.equinecare.common.base.ApiResponse;
import com.horsetrack.equinecare.modules.horse.dto.*;
import com.horsetrack.equinecare.modules.horse.service.HorseDeletionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/horses")
@RequiredArgsConstructor
public class HorseDeletionController {
    private final HorseDeletionService service;
    @PostMapping("/{horseId}/deletion-requests")
    @PreAuthorize("hasAuthority('Horse Owner')")
    public ApiResponse<HorseDeletionRequestDTO> request(@PathVariable Integer horseId, @Valid @RequestBody HorseDeletionReasonDTO body) {
        return ApiResponse.ok("Đã gửi yêu cầu xóa ngựa", service.request(horseId, body.reason()));
    }
    @GetMapping("/deletion-requests")
    @PreAuthorize("hasAnyAuthority('Horse Owner', 'Club Manager')")
    public ApiResponse<Page<HorseDeletionRequestDTO>> list(@RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok("Danh sách yêu cầu xóa ngựa", service.list(status, page, size));
    }
    @PutMapping("/deletion-requests/{requestId}/approve")
    @PreAuthorize("hasAuthority('Club Manager')")
    public ApiResponse<HorseDeletionRequestDTO> approve(@PathVariable Integer requestId, @Valid @RequestBody HorseDeletionReasonDTO body) {
        return ApiResponse.ok("Đã duyệt yêu cầu xóa ngựa", service.decide(requestId, true, body.reason()));
    }
    @PutMapping("/deletion-requests/{requestId}/reject")
    @PreAuthorize("hasAuthority('Club Manager')")
    public ApiResponse<HorseDeletionRequestDTO> reject(@PathVariable Integer requestId, @Valid @RequestBody HorseDeletionReasonDTO body) {
        return ApiResponse.ok("Đã từ chối yêu cầu xóa ngựa", service.decide(requestId, false, body.reason()));
    }
}
