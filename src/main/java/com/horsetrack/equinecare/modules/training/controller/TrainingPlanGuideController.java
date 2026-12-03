package com.horsetrack.equinecare.modules.training.controller;

import com.horsetrack.equinecare.common.base.ApiResponse;
import com.horsetrack.equinecare.modules.training.dto.PlanStaffGuideDTO;
import com.horsetrack.equinecare.modules.training.dto.TrainingPlanGuideRequestDTO;
import com.horsetrack.equinecare.modules.training.service.TrainingPlanGuideService;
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
public class TrainingPlanGuideController {
    private final TrainingPlanGuideService guidance;

    @PutMapping("/api/v1/training-plans/{planId}/guide")
    @PreAuthorize("hasAuthority('Trainer')")
    @Operation(summary = "Cập nhật hướng dẫn cho Mã phu trong giáo án đang mở")
    public ApiResponse<PlanStaffGuideDTO> update(@PathVariable Integer planId,
                                                @Valid @RequestBody TrainingPlanGuideRequestDTO request) {
        return ApiResponse.ok("Đã cập nhật hướng dẫn giáo án", guidance.update(planId, request));
    }
}
