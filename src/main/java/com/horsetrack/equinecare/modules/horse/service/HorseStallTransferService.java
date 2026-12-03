package com.horsetrack.equinecare.modules.horse.service;

import com.horsetrack.equinecare.common.exception.ResourceNotFoundException;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.GroomProfile;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.GroomProfileRepository;
import com.horsetrack.equinecare.modules.care.entity.CareTask;
import com.horsetrack.equinecare.modules.care.repository.CareTaskRepository;
import com.horsetrack.equinecare.modules.horse.dto.HorseStallTransferRequest;
import com.horsetrack.equinecare.modules.horse.dto.HorseStallTransferResult;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.entity.Stall;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.horse.repository.StallRepository;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class HorseStallTransferService {

    private final HorseRepository horses;
    private final StallRepository stalls;
    private final CareTaskRepository tasks;
    private final GroomProfileRepository grooms;
    private final AppNotificationService notifications;
    private final AuditTrail audit;

    @Transactional
    public HorseStallTransferResult transfer(Integer horseId, HorseStallTransferRequest request) {
        Horse horse = horses.findByIdForUpdate(horseId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ngựa #" + horseId));
        if (!Horse.APPROVAL_APPROVED.equals(horse.getApprovalStatus()) || horse.getStall() == null) {
            throw new IllegalArgumentException("Chỉ chuyển chuồng cho ngựa đã được duyệt và cấp chuồng.");
        }
        int oldId = horse.getStall().getStallId();
        int newId = request.stallId();
        if (oldId == newId) {
            throw new IllegalArgumentException("Chuồng đích phải khác chuồng hiện tại.");
        }

        // Hai yêu cầu dùng chung chuồng phải lấy khóa theo cùng thứ tự.
        Stall lower = lockStall(Math.min(oldId, newId));
        Stall higher = lockStall(Math.max(oldId, newId));
        Stall source = lower.getStallId() == oldId ? lower : higher;
        Stall target = lower.getStallId() == newId ? lower : higher;
        if (stalls.existsByIdAndHorseIsNotNull(newId)) {
            throw new IllegalArgumentException("Chuồng đích đã có ngựa.");
        }
        if (!"CLEAN".equals(target.getCleanStatus())) {
            throw new IllegalArgumentException("Chuồng đích phải ở trạng thái CLEAN.");
        }

        List<GroomProfile> targetGrooms = grooms.findActiveGroomsInZone(target.getBarnZone());
        User recipient = selectRecipient(targetGrooms, request.groomId());
        List<CareTask> openTasks = tasks.findOpenForUpdate(horseId);
        for (CareTask task : openTasks) {
            task.setGroom(recipient);
            task.setStall(target);
        }
        horse.setStall(target);
        source.setCleanStatus("NEEDS_CLEANING");
        source.setUpdatedAt(LocalDateTime.now());

        String note = request.note() == null || request.note().isBlank() ? "" : " | Ghi chú: " + request.note().trim();
        audit.record("TRANSFER_HORSE_STALL", "Horses", "horseId=" + horseId + " | stallId=" + oldId,
                "horseId=" + horseId + " | stallId=" + newId + " | groomId=" + recipient.getUserId()
                        + " | transferredTaskCount=" + openTasks.size() + note);

        Map<Integer, User> affected = new LinkedHashMap<>();
        for (GroomProfile groom : grooms.findActiveGroomsInZone(source.getBarnZone())) {
            affected.put(groom.getUser().getUserId(), groom.getUser());
        }
        for (GroomProfile groom : targetGrooms) {
            affected.put(groom.getUser().getUserId(), groom.getUser());
        }
        notifications.pushAll(affected.values(), "HORSE_STALL_TRANSFERRED", "Chuyển chuồng: " + horse.getHorseName(),
                "Ngựa " + horse.getHorseName() + " chuyển từ chuồng " + source.getStallCode()
                        + " sang chuồng " + target.getStallCode() + ". Groom " + recipient.getFullName()
                        + " tiếp nhận " + openTasks.size() + " việc chăm sóc." + note, "/groom");
        return new HorseStallTransferResult(horseId, oldId, source.getStallCode(), newId, target.getStallCode(),
                recipient.getUserId(), openTasks.size());
    }

    private Stall lockStall(int stallId) {
        return stalls.findByIdForUpdate(stallId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chuồng #" + stallId));
    }

    private User selectRecipient(List<GroomProfile> eligible, Integer groomId) {
        if (eligible.isEmpty()) {
            throw new IllegalArgumentException("Khu chuồng đích chưa có Groom đang hoạt động và đã xác nhận tài khoản.");
        }
        if (groomId == null) {
            if (eligible.size() == 1) {
                return eligible.get(0).getUser();
            }
            throw new IllegalArgumentException("Vui lòng chọn Groom tiếp nhận trong khu chuồng đích.");
        }
        return eligible.stream().map(GroomProfile::getUser).filter(user -> groomId.equals(user.getUserId()))
                .findFirst().orElseThrow(() -> new IllegalArgumentException(
                        "Groom tiếp nhận phải đang hoạt động, đã xác nhận tài khoản và phụ trách khu chuồng đích."));
    }
}
