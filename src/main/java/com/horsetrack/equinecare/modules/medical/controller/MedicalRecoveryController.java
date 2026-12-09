package com.horsetrack.equinecare.modules.medical.controller;

import com.horsetrack.equinecare.common.base.ApiResponse;
import com.horsetrack.equinecare.modules.medical.dto.CaseCloseRequestDTO;
import com.horsetrack.equinecare.modules.medical.dto.MedicalRecoveryDTO;
import com.horsetrack.equinecare.modules.medical.service.MedicalRecoveryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/medical/cases")
@RequiredArgsConstructor
public class MedicalRecoveryController {
    private final MedicalRecoveryService service;

    @PutMapping("/{caseRef}/recover")
    @PreAuthorize("hasAuthority('Veterinarian')")
    public ApiResponse<MedicalRecoveryDTO> recover(@PathVariable String caseRef,
            @Valid @RequestBody CaseCloseRequestDTO body) {
        return ApiResponse.ok("Đã ghi nhận kết luận hồi phục và kiểm tra điều kiện mở khóa",
                service.confirm(caseRef, body.getOutcome()));
    }

    @GetMapping("/{caseRef}/summary")
    @PreAuthorize("hasAnyAuthority('Veterinarian','Club Manager','Horse Owner','Trainer')")
    public ApiResponse<MedicalRecoveryDTO> summary(@PathVariable String caseRef) {
        return ApiResponse.ok("Tổng kết điều trị và chi phí", service.getSummary(caseRef));
    }
}
