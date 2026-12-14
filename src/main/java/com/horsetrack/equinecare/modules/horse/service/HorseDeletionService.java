package com.horsetrack.equinecare.modules.horse.service;

import com.horsetrack.equinecare.common.exception.ResourceNotFoundException;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.*;
import com.horsetrack.equinecare.modules.care.entity.CareTask;
import com.horsetrack.equinecare.modules.care.repository.CareTaskRepository;
import com.horsetrack.equinecare.modules.horse.dto.HorseDeletionRequestDTO;
import com.horsetrack.equinecare.modules.horse.entity.*;
import com.horsetrack.equinecare.modules.horse.repository.*;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class HorseDeletionService {
    private final HorseRepository horses;
    private final HorseDeletionRequestRepository requests;
    private final HorseDeletionGuard guard;
    private final UserRepository users;
    private final GroomProfileRepository grooms;
    private final StallRepository stalls;
    private final CareTaskRepository tasks;
    private final AppNotificationService notifications;
    private final AuditTrail audit;
    private final EntityManager entityManager;

    @Transactional
    public HorseDeletionRequestDTO request(Integer horseId, String reason) {
        User owner = currentUser("Horse Owner");
        // BR_F1_10: Chủ ngựa phải nêu lý do 5–1000 ký tự và chỉ được có một yêu cầu chờ duyệt mỗi ngựa.
        reason = validateReason(reason);
        Horse horse = lockHorse(horseId);
        if (!owner.getUserId().equals(horse.getOwner().getUserId()))
            throw new AccessDeniedException("Bạn chỉ được yêu cầu xóa ngựa của mình.");
        if (requests.existsByHorseIdAndStatus(horseId, "PENDING"))
            throw new IllegalArgumentException("Ngựa đã có yêu cầu xóa đang chờ duyệt.");
        // BR_F1_11: Kiểm tra hoạt động và nghĩa vụ còn mở ngay khi yêu cầu xóa.
        guard.assertDeletable(horseId);
        HorseDeletionRequest row = requests.save(HorseDeletionRequest.builder().horseId(horseId)
                .horseName(horse.getHorseName()).ownerId(owner.getUserId()).reason(reason)
                .status("PENDING").requestedAt(LocalDateTime.now()).build());
        audit.record("REQUEST_HORSE_DELETION", "Horse_Deletion_Requests", null,
                "horseId=" + horseId + " | reason=" + reason);
        notifications.pushAll(users.findByRoleNameInAndIsActiveTrue(List.of("Club Manager")),
                "HORSE_DELETION_REQUESTED", "Yêu cầu xóa ngựa " + horse.getHorseName(),
                owner.getFullName() + " yêu cầu xóa ngựa " + horse.getHorseName() + ". Lý do: " + reason, "/manager");
        return HorseDeletionRequestDTO.from(row);
    }

    @Transactional(readOnly = true)
    public Page<HorseDeletionRequestDTO> list(String status, int page, int size) {
        User user = currentUser(null);
        if (!List.of("Horse Owner", "Club Manager").contains(user.getRoleName()))
            throw new AccessDeniedException("Không có quyền xem yêu cầu xóa ngựa.");
        String filter = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (filter != null && !List.of("PENDING", "APPROVED", "REJECTED").contains(filter))
            throw new IllegalArgumentException("status chỉ nhận PENDING, APPROVED, REJECTED.");
        return requests.search("Horse Owner".equals(user.getRoleName()) ? user.getUserId() : null,
                filter, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)))
                .map(HorseDeletionRequestDTO::from);
    }

    @Transactional
    public HorseDeletionRequestDTO decide(Integer requestId, boolean approve, String note) {
        User manager = currentUser("Club Manager");
        // BR_F1_12: Quản lý CLB quyết định yêu cầu đang chờ và ghi chú 5–1000 ký tự.
        note = validateReason(note);
        // Read the immutable horse id first so every writer locks horse before request/stall.
        Integer horseId = requests.findHorseIdByRequestId(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy yêu cầu xóa ngựa."));
        Horse horse = lockHorse(horseId);
        HorseDeletionRequest row = requests.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy yêu cầu xóa ngựa."));
        if (!"PENDING".equals(row.getStatus()))
            throw new IllegalArgumentException("Yêu cầu đã được xử lý.");
        if (approve) {
            if (!row.getOwnerId().equals(horse.getOwner().getUserId()))
                throw new IllegalArgumentException("Chủ ngựa đã thay đổi; cần yêu cầu xóa mới.");
            // BR_F1_11: Kiểm tra lại điều kiện xóa tại thời điểm duyệt.
            guard.assertDeletable(horse.getHorseId());
            Map<Integer, User> affected = affectedStaff(horse);
            releaseStall(horse, affected);
            // BR_F1_12: Giải phóng chuồng, xóa mềm và gỡ HLV để giữ lịch sử.
            horse.setDeletedAt(LocalDateTime.now());
            horse.setAssignedTrainer(null);
            notifications.pushAll(affected.values(), "HORSE_DELETED", "Ngựa " + horse.getHorseName() + " đã rời hệ thống",
                    "Quản lý đã duyệt yêu cầu xóa ngựa " + horse.getHorseName() + ". Lý do: " + row.getReason(), null);
        }
        row.setStatus(approve ? "APPROVED" : "REJECTED");
        row.setDecidedAt(LocalDateTime.now());
        row.setDecidedBy(manager.getUserId());
        row.setDecisionNote(note);
        audit.record(approve ? "APPROVE_HORSE_DELETION" : "REJECT_HORSE_DELETION", "Horse_Deletion_Requests",
                "requestId=" + requestId + " | status=PENDING", "horseId=" + horse.getHorseId()
                        + " | status=" + row.getStatus() + " | ownerReason=" + row.getReason() + " | decisionNote=" + note);
        notifications.push(horse.getOwner(), "HORSE_DELETION_" + row.getStatus(),
                (approve ? "Đã duyệt" : "Đã từ chối") + " yêu cầu xóa ngựa " + horse.getHorseName(),
                "Quản lý đã " + (approve ? "duyệt" : "từ chối") + " yêu cầu xóa. Lý do: " + note, "/owner");
        return HorseDeletionRequestDTO.from(row);
    }

    private Map<Integer, User> affectedStaff(Horse horse) {
        Map<Integer, User> staff = new LinkedHashMap<>();
        if (horse.getAssignedTrainer() != null) staff.put(horse.getAssignedTrainer().getUserId(), horse.getAssignedTrainer());
        // Closed cases/protocols still identify the veterinarians responsible for this horse.
        List<?> vetIds = entityManager.createNativeQuery("SELECT assigned_vet_id FROM Vet_Cases WHERE horse_id = ?1 AND assigned_vet_id IS NOT NULL "
                        + "UNION SELECT vet_id FROM Treatment_Protocols WHERE horse_id = ?1 AND vet_id IS NOT NULL")
                .setParameter(1, horse.getHorseId()).getResultList();
        for (Object id : vetIds) users.findById(((Number) id).intValue()).ifPresent(u -> staff.put(u.getUserId(), u));
        return staff;
    }

    private void releaseStall(Horse horse, Map<Integer, User> affected) {
        if (horse.getStall() == null) return;
        Stall stall = stalls.findByIdForUpdate(horse.getStall().getStallId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chuồng ngựa."));
        List<User> zoneGrooms = grooms.findActiveGroomsInZone(stall.getBarnZone()).stream().map(g -> g.getUser())
                .sorted(Comparator.comparing(User::getUserId)).toList();
        if (zoneGrooms.isEmpty()) throw new IllegalArgumentException("Cần phân công Groom đang hoạt động cho khu chuồng trước khi duyệt xóa ngựa.");
        zoneGrooms.forEach(g -> affected.put(g.getUserId(), g));
        horse.setStall(null);
        stall.setHorse(null);
        // BR_F4_11: Chuồng vừa trống cần dọn, tự giao việc và báo cho nhân viên trong khu.
        stall.setCleanStatus("NEEDS_CLEANING");
        LocalDateTime now = LocalDateTime.now();
        stall.setUpdatedAt(now);
        for (CareTask stale : tasks.findOpenStallCleaningForUpdate(stall.getStallId())) stale.setStatus("SKIPPED");
        User cleaner = zoneGrooms.get(0);
        tasks.save(CareTask.builder().taskType("CLEAN").title("Dọn chuồng " + stall.getStallCode())
                .stall(stall).groom(cleaner).taskDate(now.toLocalDate()).scheduledTime(now.toLocalTime())
                .status("TODO").isMedicalDiet(false).createdAt(now)
                .instructions("Vệ sinh chuồng sau khi ngựa " + horse.getHorseName() + " rời câu lạc bộ.").build());
        notifications.push(cleaner, "STALL_CLEANING_ASSIGNED", "Việc mới: Dọn chuồng " + stall.getStallCode(),
                "Ngựa " + horse.getHorseName() + " đã rời chuồng. Vui lòng dọn chuồng và xác nhận hoàn thành.", "/groom");
    }

    private Horse lockHorse(Integer id) {
        return horses.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ngựa #" + id));
    }
    private User currentUser(String role) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) throw new AccessDeniedException("Vui lòng đăng nhập.");
        User user = users.findByUsername(authentication.getName())
                .orElseThrow(() -> new AccessDeniedException("Không tìm thấy người dùng."));
        if (role != null && !role.equals(user.getRoleName())) throw new AccessDeniedException("Không có quyền thực hiện thao tác này.");
        return user;
    }
    private String validateReason(String value) {
        if (value == null || value.trim().length() < 5 || value.trim().length() > 1000)
            throw new IllegalArgumentException("Lý do phải có từ 5 đến 1000 ký tự.");
        return value.trim();
    }
}
