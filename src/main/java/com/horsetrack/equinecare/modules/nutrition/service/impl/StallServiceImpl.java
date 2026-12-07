package com.horsetrack.equinecare.modules.nutrition.service.impl;

import com.horsetrack.equinecare.modules.horse.repository.StallRepository;
import com.horsetrack.equinecare.modules.nutrition.dto.StallResponseDTO;
import com.horsetrack.equinecare.modules.nutrition.service.StallService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StallServiceImpl implements StallService {

    private final StallRepository stallRepository;
    private final com.horsetrack.equinecare.modules.auth.repository.UserRepository userRepository;
    private final com.horsetrack.equinecare.modules.auth.repository.GroomProfileRepository groomProfileRepository;
    private final com.horsetrack.equinecare.modules.audit.service.AuditTrail auditTrail;
    private final com.horsetrack.equinecare.modules.care.repository.CareTaskRepository careTasks;
    private final com.horsetrack.equinecare.modules.care.service.HorseScheduleGuard scheduleGuard;

    @Override
    @Transactional
    public StallResponseDTO createStall(com.horsetrack.equinecare.modules.nutrition.dto.StallCreateRequestDTO request) {
        String code = java.text.Normalizer.normalize(request.stallCode(), java.text.Normalizer.Form.NFC)
                .strip().toUpperCase(java.util.Locale.ROOT);
        String zone = java.text.Normalizer.normalize(request.barnZone(), java.text.Normalizer.Form.NFC).strip();
        if (code.isBlank() || code.length() > 20 || zone.isBlank() || zone.length() > 50) {
            throw new IllegalArgumentException("Mã chuồng và khu chuồng phải hợp lệ, tối đa 20 và 50 ký tự.");
        }
        if (stallRepository.existsByNormalizedCode(code)) {
            throw new IllegalArgumentException("Mã chuồng " + code + " đã tồn tại.");
        }
        // Giữ cách viết khu hiện có để sơ đồ không tách cùng một khu thành hai nhóm.
        String normalizedZone = zone;
        zone = stallRepository.findDistinctBarnZones().stream().filter(java.util.Objects::nonNull)
                .filter(existing -> java.text.Normalizer.normalize(existing, java.text.Normalizer.Form.NFC)
                        .strip().equalsIgnoreCase(normalizedZone))
                .findFirst().orElse(zone);
        var stall = com.horsetrack.equinecare.modules.horse.entity.Stall.builder()
                .stallCode(code).barnZone(zone).cleanStatus("CLEAN")
                .monthlyBaseFee(request.monthlyBaseFee() != null ? request.monthlyBaseFee() : java.math.BigDecimal.ZERO)
                .updatedAt(java.time.LocalDateTime.now()).build();
        try {
            stall = stallRepository.saveAndFlush(stall);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            // SQL Server vẫn bảo vệ unique khi hai yêu cầu cùng vượt qua bước kiểm tra trước.
            if (ex.getMostSpecificCause() instanceof java.sql.SQLException sql
                    && (sql.getErrorCode() == 2601 || sql.getErrorCode() == 2627)) {
                throw new IllegalArgumentException("Mã chuồng " + code + " đã tồn tại.", ex);
            }
            throw ex;
        }
        auditTrail.record("CREATE_STALL", "Stalls", null,
                "stallId=" + stall.getStallId() + " | code=" + code + " | zone=" + zone
                        + " | monthlyBaseFee=" + stall.getMonthlyBaseFee());
        return toDto(stall);
    }

    @Override
    @Transactional(readOnly = true)
    public List<StallResponseDTO> getStallMap() {
        return stallRepository.findAllWithHorse().stream().map(StallServiceImpl::toDto).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public StallResponseDTO updateCleanStatus(Integer stallId, com.horsetrack.equinecare.modules.nutrition.dto.StallCleanStatusDTO request) {
        var stall = stallRepository.findByIdForUpdate(stallId)
                .orElseThrow(() -> new com.horsetrack.equinecare.common.exception.ResourceNotFoundException("Không tìm thấy chuồng với ID: " + stallId));
        String username = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName();
        var user = userRepository.findByUsername(username)
                .orElseThrow(() -> new com.horsetrack.equinecare.common.exception.ResourceNotFoundException("Không tìm thấy người dùng: " + username));
        if ("Groom".equals(user.getRoleName())) {
            String zone = groomProfileRepository.findById(user.getUserId()).map(gp -> gp.getAssignedBarnZone()).orElse(null);
            if (zone == null || stall.getBarnZone() == null || !zone.trim().equalsIgnoreCase(stall.getBarnZone().trim())) {
                throw new org.springframework.security.access.AccessDeniedException("Chuồng " + stall.getStallCode() + " không thuộc khu bạn phụ trách");
            }
        }
        String status = request.getStatus().trim().toUpperCase();
        if ("CLEAN".equals(status) && !careTasks.findOpenStallCleaningForUpdate(stallId).isEmpty()) {
            throw new IllegalArgumentException("Chuồng đang có việc dọn chưa hoàn thành. Nhân viên được giao cần xác nhận trong Việc hôm nay.");
        }
        String before = stall.getCleanStatus();
        if (status.equals(before)) {
            return toDto(stall);
        }
        if ("CLEAN".equals(status) && "Groom".equals(user.getRoleName())) {
            scheduleGuard.assertGroomCanClean(user.getUserId());
        }
        stall.setCleanStatus(status);
        stall.setUpdatedAt(java.time.LocalDateTime.now());
        stallRepository.save(stall);
        auditTrail.record("UPDATE_STALL_STATUS", "Stalls", "clean_status=" + before,
                "clean_status=" + status + " | chuồng " + stall.getStallCode()
                        + (request.getNote() != null && !request.getNote().isBlank() ? " | " + request.getNote().trim() : ""));
        return toDto(stall);
    }

    @Override
    @Transactional
    public void markCleanedByTask(com.horsetrack.equinecare.modules.horse.entity.Stall stall, String taskLabel) {
        if (stall == null) {
            return;
        }
        stall = stallRepository.findByIdForUpdate(stall.getStallId())
                .orElseThrow(() -> new com.horsetrack.equinecare.common.exception.ResourceNotFoundException("Không tìm thấy chuồng của việc dọn chuồng"));
        if ("CLEAN".equals(stall.getCleanStatus()) || "MAINTENANCE".equals(stall.getCleanStatus())) {
            return;
        }
        String before = stall.getCleanStatus();
        stall.setCleanStatus("CLEAN");
        stall.setUpdatedAt(java.time.LocalDateTime.now());
        stallRepository.save(stall);
        auditTrail.record("UPDATE_STALL_STATUS", "Stalls", "clean_status=" + before,
                "clean_status=CLEAN | chuồng " + stall.getStallCode() + " | hoàn thành " + taskLabel);
    }

    private static StallResponseDTO toDto(com.horsetrack.equinecare.modules.horse.entity.Stall stall) {
        return StallResponseDTO.builder()
                .stallId(stall.getStallId())
                .stallCode(stall.getStallCode())
                .barnZone(stall.getBarnZone())
                .cleanStatus(stall.getCleanStatus())
                .monthlyBaseFee(stall.getMonthlyBaseFee())
                .capacity(stall.getCapacity() != null ? stall.getCapacity() : 1)
                .currentHorseId(stall.getHorse() != null ? stall.getHorse().getHorseId() : null)
                .horseName(stall.getHorse() != null ? stall.getHorse().getHorseName() : null)
                .isLocked(stall.getHorse() != null ? stall.getHorse().getIsLocked() : null)
                .horseHealthStatus(stall.getHorse() != null ? stall.getHorse().getHealthStatus() : null)
                .build();
    }
}
