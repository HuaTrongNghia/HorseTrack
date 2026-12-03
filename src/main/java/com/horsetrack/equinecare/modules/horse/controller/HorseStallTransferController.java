package com.horsetrack.equinecare.modules.horse.controller;

import com.horsetrack.equinecare.common.base.ApiResponse;
import com.horsetrack.equinecare.modules.horse.dto.HorseStallTransferRequest;
import com.horsetrack.equinecare.modules.horse.dto.HorseStallTransferResult;
import com.horsetrack.equinecare.modules.horse.service.HorseStallTransferService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class HorseStallTransferController {

    private final HorseStallTransferService transferService;

    @PutMapping("/api/v1/horses/{horseId}/stall")
    @PreAuthorize("hasAuthority('Club Manager')")
    @Operation(summary = "Chuyển chuồng và bàn giao việc chăm sóc")
    public ApiResponse<HorseStallTransferResult> transfer(@PathVariable Integer horseId,
                                                          @Valid @RequestBody HorseStallTransferRequest request) {
        return ApiResponse.ok("Đã chuyển chuồng và bàn giao việc chăm sóc", transferService.transfer(horseId, request));
    }
}
