package com.horsetrack.equinecare.modules.training.controller;

import com.horsetrack.equinecare.common.base.ApiResponse;
import com.horsetrack.equinecare.modules.training.dto.SessionEvaluateRequestDTO;
import com.horsetrack.equinecare.modules.training.dto.SessionExecuteRequestDTO;
import com.horsetrack.equinecare.modules.training.dto.TrainerScheduleDTO;
import com.horsetrack.equinecare.modules.training.service.TrainingExecutionService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/training-sessions")
@RequiredArgsConstructor
@PreAuthorize("hasAnyAuthority('Trainer', 'Groom', 'Club Manager')")
public class TrainingExecutionController {

    private final TrainingExecutionService trainingExecutionService;
    private final com.horsetrack.equinecare.modules.training.service.SessionMonitorService sessionMonitorService;
    private final com.horsetrack.equinecare.modules.training.service.TrainingAdminService trainingAdminService;

    private final com.horsetrack.equinecare.modules.training.service.GroomSessionStopService groomSessionStopService;

    @PutMapping("/{sessionId}/groom-stop")
    @PreAuthorize("hasAuthority('Groom')")
    @Operation(summary = "Mã phu dừng phiên khi HLV chưa phản hồi quá hạn")
    public ResponseEntity<ApiResponse<com.horsetrack.equinecare.modules.training.dto.SessionStopResultDTO>> groomStop(
            @PathVariable Integer sessionId,
            @Valid @RequestBody com.horsetrack.equinecare.modules.training.dto.GroomSessionStopRequestDTO request) {
        return ResponseEntity.ok(ApiResponse.ok("Đã dừng phiên và gửi bác sĩ", groomSessionStopService.stop(sessionId, request)));
    }

    @PutMapping("/{sessionId}/force-close")
    @PreAuthorize("hasAuthority('Club Manager')")
    @io.swagger.v3.oas.annotations.Operation(summary = "Đóng cưỡng chế buổi tập (Quản lý CLB)",
            description = "Gỡ kẹt buổi tập bị bỏ dở. Chưa bắt đầu (PENDING / CONFIRMED) → CANCELLED, đang tập / tạm dừng → STOPPED. Bắt buộc lý do. "
                    + "Không áp dụng cho buổi chờ bác sĩ (WAITING_VET). Ghi Audit_Logs, báo HLV và Mã phu. Hệ thống cũng tự đóng buổi quá app.training.stale-session-hours (mặc định 24 giờ).")
    public ResponseEntity<com.horsetrack.equinecare.common.base.ApiResponse<String>> forceClose(@PathVariable Integer sessionId,
            @jakarta.validation.Valid @RequestBody com.horsetrack.equinecare.modules.training.dto.PlanCancelRequestDTO request) {
        return ResponseEntity.ok(com.horsetrack.equinecare.common.base.ApiResponse.ok("Đã đóng buổi tập", trainingAdminService.forceCloseSession(sessionId, request.getReason())));
    }

    @GetMapping("/my-schedule")
    @Operation(summary = "Lịch tập của tôi", description = "startDate và endDate dạng yyyy-MM-dd.")
    public ResponseEntity<ApiResponse<List<TrainerScheduleDTO>>> getMySchedule(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        List<TrainerScheduleDTO> schedule = trainingExecutionService.getMySchedule(startDate, endDate);
        return ResponseEntity.ok(ApiResponse.ok("Fetched my schedule successfully", schedule));
    }

    // Groom xác nhận nhận buổi tập; giáo án chuyển sang ACTIVE khi đã có buổi được xác nhận và tới ngày bắt đầu
    @PutMapping("/{sessionId}/confirm")
    @PreAuthorize("hasAuthority('Groom')")
    @Operation(summary = "Groom xác nhận buổi tập", description = "Giáo án chuyển ACTIVE khi đã có buổi được xác nhận và tới ngày bắt đầu.")
    public ResponseEntity<ApiResponse<String>> confirmSession(@PathVariable Integer sessionId) {
        String planStatus = trainingExecutionService.confirmSession(sessionId);
        String message = "ACTIVE".equalsIgnoreCase(planStatus)
                ? "Đã xác nhận buổi tập. Giáo án đang chạy."
                : "Đã xác nhận buổi tập. Giáo án sẽ chạy khi tới ngày bắt đầu.";
        return ResponseEntity.ok(ApiResponse.ok(message, planStatus));
    }

    // F22-02: Groom bắt đầu đúng ngày, sớm tối đa 30 phút (CONFIRMED -> IN_PROGRESS).
    @PutMapping("/{sessionId}/start")
    @PreAuthorize("hasAuthority('Groom')")
    @Operation(summary = "Bắt đầu buổi tập", description = "Buổi đã xác nhận, đúng ngày tập, chỉ bắt đầu từ 30 phút trước giờ được giao. CONFIRMED sang IN_PROGRESS; quá sớm trả HTTP 400 kèm giờ được phép bắt đầu.")
    public ResponseEntity<ApiResponse<com.horsetrack.equinecare.modules.training.dto.TrainingSessionDTO>> startSession(@PathVariable Integer sessionId) {
        return ResponseEntity.ok(ApiResponse.ok("Đã bắt đầu buổi tập", sessionMonitorService.start(sessionId)));
    }

    // Groom nhập chỉ số; vượt ngưỡng thì buổi tập tự tạm dừng (PAUSED_PENDING_TRAINER) và báo HLV
    @PostMapping("/{sessionId}/readings")
    @PreAuthorize("hasAuthority('Groom')")
    @Operation(summary = "Ghi chỉ số buổi tập", description = "Vượt ngưỡng nhịp tim hoặc tốc độ thì buổi tự tạm dừng (PAUSED_PENDING_TRAINER) và báo HLV.")
    public ResponseEntity<ApiResponse<com.horsetrack.equinecare.modules.training.dto.TrainingSessionDTO>> addReading(
            @PathVariable Integer sessionId,
            @Valid @RequestBody com.horsetrack.equinecare.modules.training.dto.SessionReadingRequestDTO request) {
        var dto = sessionMonitorService.addReading(sessionId, request);
        String message = "PAUSED_PENDING_TRAINER".equals(dto.getStatus())
                ? "Chỉ số vượt ngưỡng: buổi tập đã tạm dừng và báo HLV. " + dto.getPausedReason()
                : "Đã ghi nhận chỉ số";
        return ResponseEntity.ok(ApiResponse.ok(message, dto));
    }

    // Groom nhập nhịp tim hồi phục khi buổi tập đang tạm dừng
    @PostMapping("/{sessionId}/recovery")
    @PreAuthorize("hasAuthority('Groom')")
    @Operation(summary = "Ghi nhịp tim hồi phục", description = "Khi buổi tập đang tạm dừng chờ HLV.")
    public ResponseEntity<ApiResponse<com.horsetrack.equinecare.modules.training.dto.TrainingSessionDTO>> addRecovery(
            @PathVariable Integer sessionId,
            @Valid @RequestBody com.horsetrack.equinecare.modules.training.dto.SessionRecoveryRequestDTO request) {
        return ResponseEntity.ok(ApiResponse.ok("Đã ghi nhận nhịp tim hồi phục", sessionMonitorService.addRecovery(sessionId, request)));
    }

    // Phiên mô phỏng: ngựa hồi phục trước lần vượt ngưỡng thứ 5 (chưa báo HLV) thì Groom cho tập tiếp
    @PutMapping("/{sessionId}/resume-training")
    @PreAuthorize("hasAuthority('Groom')")
    @Operation(summary = "Groom cho phiên mô phỏng tập tiếp sau hồi phục", description = "Chỉ khi ngựa đã hồi phục (recoveryState RECOVERED) và chưa có cảnh báo nào gửi HLV; còn cảnh báo thì 409.")
    public ResponseEntity<ApiResponse<com.horsetrack.equinecare.modules.training.dto.TrainingSessionDTO>> resumeTraining(@PathVariable Integer sessionId) {
        return ResponseEntity.ok(ApiResponse.ok("Tiếp tục tập sau hồi phục", sessionMonitorService.resumeTraining(sessionId)));
    }

    // HLV xác nhận đã nhận cảnh báo (UNSEEN sang ACKNOWLEDGED) trước khi dừng hoặc điều chỉnh
    @PutMapping("/{sessionId}/acknowledge-alert")
    @PreAuthorize("hasAuthority('Trainer')")
    @Operation(summary = "HLV xác nhận cảnh báo", description = "Chuyển các cảnh báo Chưa xem sang Đã nhận. Không còn cảnh báo mới thì 400.")
    public ResponseEntity<ApiResponse<com.horsetrack.equinecare.modules.training.dto.TrainingSessionDTO>> acknowledgeAlert(@PathVariable Integer sessionId) {
        return ResponseEntity.ok(ApiResponse.ok("Đã nhận cảnh báo", sessionMonitorService.acknowledgeAlert(sessionId)));
    }

    // HLV điều chỉnh và cho tập tiếp ngay; khóa huấn luyện y tế vẫn có hiệu lực.
    @PutMapping("/{sessionId}/resume")
    @PreAuthorize("hasAuthority('Trainer')")
    @Operation(summary = "Điều chỉnh và cho buổi tập tiếp tục", description = "HLV quyết định tập tiếp ngay sau điều chỉnh, không bắt buộc có nhịp tim hồi phục. Ngựa bị khóa y tế không được tiếp tục. Áp dụng thay đổi cho phần còn lại và các phiên chưa bắt đầu trong cùng giai đoạn.")
    public ResponseEntity<ApiResponse<com.horsetrack.equinecare.modules.training.dto.TrainingSessionDTO>> resumeSession(
            @PathVariable Integer sessionId,
            @Valid @RequestBody com.horsetrack.equinecare.modules.training.dto.SessionResumeRequestDTO request) {
        return ResponseEntity.ok(ApiResponse.ok("Buổi tập tiếp tục", sessionMonitorService.resume(sessionId, request)));
    }

    // HLV phụ trách dừng buổi tập đang tạm dừng vì chỉ số vượt ngưỡng: buổi tập kết thúc ngay (STOPPED), HLV đánh giá được.
    // Mặc định gửi ca cho bác sĩ và trả mã ca; bác sĩ quyết định khóa / không khóa huấn luyện sau.
    @PutMapping("/{sessionId}/stop")
    @PreAuthorize("hasAuthority('Trainer')")
    @Operation(summary = "Dừng buổi tập", description = "HLV dừng buổi đang tạm dừng vì vượt ngưỡng: buổi tập kết thúc ngay (STOPPED), đánh giá được bằng /evaluate. Mặc định gửi ca cho bác sĩ và trả mã ca.")
    public ResponseEntity<ApiResponse<com.horsetrack.equinecare.modules.training.dto.SessionStopResultDTO>> stopSession(
            @PathVariable Integer sessionId,
            @Valid @RequestBody com.horsetrack.equinecare.modules.training.dto.SessionStopRequestDTO request) {
        var result = trainingExecutionService.stopSession(sessionId, request);
        String message = result.getCaseCode() != null
                ? "Đã kết thúc buổi tập và gửi ca " + result.getCaseCode() + " cho bác sĩ. HLV có thể đánh giá buổi tập."
                : "Đã dừng và kết thúc buổi tập.";
        return ResponseEntity.ok(ApiResponse.ok(message, result));
    }

    @PutMapping("/{sessionId}/execute")
    @Operation(summary = "Hoàn thành hoặc hủy buổi tập", description = "Phải được Groom xác nhận trước khi hoàn thành. Ngựa bị VetLock thì không hoàn thành được, chỉ được hủy. Hủy bắt buộc ghi lý do trong notes.")
    public ResponseEntity<ApiResponse<Void>> executeSession(
            @PathVariable Integer sessionId,
            @Valid @RequestBody SessionExecuteRequestDTO request) {
        trainingExecutionService.executeSession(sessionId, request);
        return ResponseEntity.ok(ApiResponse.ok("Session executed successfully", null));
    }

    // HLV hoặc Quản lý CLB đánh giá phong độ sau buổi tập
    @PutMapping("/{sessionId}/evaluate")
    @PreAuthorize("hasAnyAuthority('Trainer', 'Club Manager')")
    @Operation(summary = "Đánh giá buổi tập", description = "HLV đánh giá phong độ sau buổi tập.")
    public ResponseEntity<ApiResponse<Void>> evaluateSession(
            @PathVariable Integer sessionId,
            @Valid @RequestBody SessionEvaluateRequestDTO request) {
        trainingExecutionService.evaluateSession(sessionId, request);
        return ResponseEntity.ok(ApiResponse.ok("Đã đánh giá buổi tập thành công", null));
    }
}
