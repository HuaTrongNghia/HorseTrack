package com.horsetrack.equinecare.modules.presence.controller;

import com.horsetrack.equinecare.common.base.ApiResponse;
import com.horsetrack.equinecare.modules.presence.dto.PresenceDTO;
import com.horsetrack.equinecare.modules.presence.service.PresenceService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/presence")
@RequiredArgsConstructor
public class PresenceController {

    private final PresenceService presenceService;

    @GetMapping
    @PreAuthorize("hasAuthority('Club Manager')")
    @Operation(summary = "Người dùng và thiết bị đang truy cập",
            description = "Online = có gửi yêu cầu trong onlineWindowMinutes phút gần đây. Trạng thái online giữ trong bộ nhớ, tính lại từ trackingSince khi backend khởi động lại.")
    public ResponseEntity<ApiResponse<PresenceDTO>> current() {
        return ResponseEntity.ok(ApiResponse.ok("Lấy danh sách đang truy cập thành công", presenceService.current()));
    }
}
