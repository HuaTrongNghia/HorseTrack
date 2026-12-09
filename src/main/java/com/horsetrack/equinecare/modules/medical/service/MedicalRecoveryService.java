package com.horsetrack.equinecare.modules.medical.service;

import com.horsetrack.equinecare.common.exception.ConflictException;
import com.horsetrack.equinecare.common.exception.ResourceNotFoundException;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.finance.entity.Invoice;
import com.horsetrack.equinecare.modules.finance.entity.PaymentTransaction;
import com.horsetrack.equinecare.modules.finance.event.ProtocolPaymentSettledEvent;
import com.horsetrack.equinecare.modules.finance.repository.InvoiceRepository;
import com.horsetrack.equinecare.modules.finance.service.ProtocolPhaseBilling;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.medical.dto.MedicalRecoveryDTO;
import com.horsetrack.equinecare.modules.medical.entity.TreatmentProtocol;
import com.horsetrack.equinecare.modules.medical.entity.VetCase;
import com.horsetrack.equinecare.modules.medical.repository.TreatmentProtocolRepository;
import com.horsetrack.equinecare.modules.medical.repository.VetCaseRepository;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.training.service.TrainingLockHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class MedicalRecoveryService {
    private static final Set<String> FINISHED = Set.of("COMPLETED", "CANCELLED", "SUPERSEDED");
    private final HorseRepository horses;
    private final VetCaseRepository cases;
    private final TreatmentProtocolRepository protocols;
    private final InvoiceRepository invoices;
    private final UserRepository users;
    private final ProtocolPhaseBilling billing;
    private final TrainingLockHandler training;
    private final AppNotificationService notifications;
    private final AuditTrail audit;
    private final TreatmentProtocolMapper mapper;

    @Transactional
    public MedicalRecoveryDTO confirm(String caseRef, String outcome) {
        User vet = currentUser();
        if (!"Veterinarian".equals(vet.getRoleName())) throw new AccessDeniedException("Chỉ bác sĩ được xác nhận hồi phục.");
        if (outcome == null || outcome.trim().length() < 5 || outcome.trim().length() > 1000)
            throw new IllegalArgumentException("Kết luận hồi phục cần từ 5 đến 1000 ký tự.");
        VetCase initial = findCase(caseRef);
        Horse horse = horses.findByIdForUpdate(initial.getHorse().getHorseId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ngựa."));
        VetCase c = cases.findByIdForUpdate(initial.getCaseId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ca khám."));
        cases.findFirstByHorse_HorseIdAndStatusNotOrderByCaseIdDesc(horse.getHorseId(), "CANCELLED").ifPresent(latest -> {
            if (!latest.getCaseId().equals(c.getCaseId()))
                throw new ConflictException("Cần xác nhận hồi phục ca hiện tại " + latest.getCaseCode() + ", không dùng ca lịch sử để mở khóa.");
        });
        if ("CANCELLED".equals(c.getStatus())) throw new ConflictException("Ca đã hủy, không xác nhận hồi phục.");
        assertNoOpenProtocols(horse);
        if (horse.getMedicalRecoveredAt() != null && Objects.equals(horse.getMedicalRecoveryCaseId(), c.getCaseId())) {
            tryClear(horse, c);
            return summary(c);
        }
        LocalDateTime now = LocalDateTime.now();
        c.setStatus("CLOSED");
        c.setOutcome(outcome.trim());
        c.setAssignedVet(vet);
        c.setClosedAt(now);
        cases.saveAndFlush(c);
        horse.setMedicalRecoveredAt(now);
        horse.setMedicalRecoveryCaseId(c.getCaseId());
        horses.save(horse);
        audit.record("CONFIRM_MEDICAL_RECOVERY", "Vet_Cases", "case=" + c.getCaseCode(),
                "clinically_recovered=true | horse_id=" + horse.getHorseId() + " | " + outcome.trim());
        if (!tryClear(horse, c)) {
            notifications.push(horse.getOwner(), "MEDICAL_RECOVERED_AWAITING_CLEARANCE",
                    "Đã xác nhận hồi phục cho " + horse.getHorseName(),
                    outcome.trim() + ". Khóa tập còn hiệu lực cho đến khi hoàn tất điều kiện mở khóa và chi phí ca "
                            + c.getCaseCode() + ".", "/owner/invoices");
        }
        return summary(c);
    }

    @Transactional(readOnly = true)
    public MedicalRecoveryDTO getSummary(String caseRef) {
        VetCase c = findCase(caseRef);
        User user = currentUser();
        Horse horse = c.getHorse();
        boolean allowed = Set.of("Veterinarian", "Club Manager").contains(user.getRoleName())
                || ("Horse Owner".equals(user.getRoleName()) && horse.getOwner() != null
                    && user.getUserId().equals(horse.getOwner().getUserId()))
                || ("Trainer".equals(user.getRoleName()) && horse.getAssignedTrainer() != null
                    && user.getUserId().equals(horse.getAssignedTrainer().getUserId()));
        if (!allowed) throw new AccessDeniedException("Bạn không có quyền xem tổng kết ca này.");
        return summary(c);
    }

    // Compatibility for the existing direct unlock API: the veterinarian is making the clinical decision now.
    @Transactional
    public void release(Integer horseId) {
        Horse horse = horses.findByIdForUpdate(horseId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ngựa."));
        if (!Boolean.TRUE.equals(horse.getIsLocked())) throw new ConflictException("Ngựa hiện chưa bị khóa y tế.");
        assertNoOpenProtocols(horse);
        List<TreatmentProtocol> relevant = protocols.search(null, horseId).stream()
                .filter(p -> !"CANCELLED".equals(p.getState()) && !"SUPERSEDED".equals(p.getState())).toList();
        Integer caseId = horse.getMedicalRecoveryCaseId();
        if (horse.getMedicalRecoveredAt() == null && !relevant.isEmpty()) caseId = relevant.getFirst().getCaseId();
        if (caseId != null) {
            VetCase c = cases.findById(caseId).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ca khám."));
            if (horse.getMedicalRecoveredAt() == null || !Objects.equals(horse.getMedicalRecoveryCaseId(), caseId))
                throw new ConflictException("Bác sĩ cần xác nhận hồi phục ca " + c.getCaseCode() + " trước khi mở khóa.");
            if (!tryClear(horse, c)) throw new ConflictException("Ca còn công nợ hoặc ngựa còn ca khám chưa đóng.");
            return;
        }
        if (relevant.stream().limit(1).anyMatch(billing::hasOutstandingBalance))
            throw new ConflictException("Phác đồ còn chi phí chưa thanh toán.");
        if (!cases.findByHorse_HorseIdAndStatusNotIn(horseId, List.of("CLOSED", "CANCELLED")).isEmpty())
            throw new ConflictException("Ngựa còn ca khám chưa đóng.");
        horse.setMedicalRecoveredAt(LocalDateTime.now());
        clear(horse);
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void afterPayment(ProtocolPaymentSettledEvent event) {
        protocols.findById(event.protocolId()).ifPresent(p -> {
            Horse horse = horses.findByIdForUpdate(p.getHorse().getHorseId()).orElse(null);
            if (horse == null || horse.getMedicalRecoveredAt() == null
                    || !Objects.equals(horse.getMedicalRecoveryCaseId(), p.getCaseId())) return;
            if (p.getCaseId() != null) cases.findById(p.getCaseId()).ifPresent(c -> tryClear(horse, c));
        });
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void retryClear(Integer horseId) {
        Horse horse = horses.findByIdForUpdate(horseId).orElse(null);
        if (horse != null && horse.getMedicalRecoveredAt() != null && horse.getMedicalRecoveryCaseId() != null)
            cases.findById(horse.getMedicalRecoveryCaseId()).ifPresent(c -> tryClear(horse, c));
    }

    private boolean tryClear(Horse horse, VetCase c) {
        if (!Boolean.TRUE.equals(horse.getIsLocked())) return true;
        if (horse.getMedicalRecoveredAt() == null || !Objects.equals(horse.getMedicalRecoveryCaseId(), c.getCaseId())
                || !"CLOSED".equals(c.getStatus())) return false;
        if (protocols.search(null, horse.getHorseId()).stream().anyMatch(p -> !FINISHED.contains(p.getState()))) return false;
        if (!cases.findByHorse_HorseIdAndStatusNotIn(horse.getHorseId(), List.of("CLOSED", "CANCELLED")).isEmpty()) return false;
        if (protocols.findByCaseId(c.getCaseId()).stream().anyMatch(billing::hasOutstandingBalance)) return false;
        clear(horse);
        MedicalRecoveryDTO report = summary(c);
        notifications.push(horse.getOwner(), "MEDICAL_CASE_SUMMARY", "Tổng kết điều trị " + c.getCaseCode(),
                c.getOutcome() + ". Chi phí " + report.totalBilled().toPlainString()
                        + " đồng, còn phải thanh toán " + report.totalOutstanding().toPlainString()
                        + " đồng. Đã mở khóa y tế.", "/owner/horses/" + horse.getHorseId());
        return true;
    }

    private void clear(Horse horse) {
        horse.setIsLocked(false);
        horse.setHealthStatus("HEALTHY");
        horses.save(horse);
        training.onHorseUnlocked(horse);
        audit.record("VET_UNLOCK", "Horses", "isLocked=true",
                "isLocked=false | horse_id=" + horse.getHorseId() + " | recovered and financially cleared");
        notifications.push(horse.getAssignedTrainer(), "MEDICAL_CLEARED", "Ngựa " + horse.getHorseName() + " đã mở khóa y tế",
                "Bác sĩ đã xác nhận hồi phục và hoàn tất điều kiện tài chính.", "/trainer/horses/" + horse.getHorseId());
    }

    private void assertNoOpenProtocols(Horse horse) {
        if (protocols.search(null, horse.getHorseId()).stream().anyMatch(p -> !FINISHED.contains(p.getState())))
            throw new ConflictException("Phải hoàn thành hoặc kết thúc các phác đồ trước khi xác nhận hồi phục.");
    }

    private MedicalRecoveryDTO summary(VetCase c) {
        Horse horse = c.getHorse();
        List<TreatmentProtocol> scoped = protocols.findByCaseId(c.getCaseId());
        List<Invoice> scopedInvoices = scoped.stream().flatMap(p ->
                invoices.findByInvoiceCodeStartingWithAndPaymentStatusNotOrderByInvoiceIdDesc(
                        String.format("GD-%06d-", p.getProtocolId()), Invoice.CANCELLED).stream()).toList();
        var bills = scopedInvoices.stream().map(i -> {
            BigDecimal amount = i.getFinalPayableAmount() == null ? BigDecimal.ZERO : i.getFinalPayableAmount();
            BigDecimal paid = i.getTransactions().stream().filter(t -> PaymentTransaction.VERIFIED.equals(t.getPaymentStatus()))
                    .map(t -> t.getAmountPaid() == null ? BigDecimal.ZERO : t.getAmountPaid()).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (Invoice.PAID.equals(i.getPaymentStatus()) && paid.signum() == 0) paid = amount;
            BigDecimal outstanding = i.isOpen() ? amount.subtract(paid).max(BigDecimal.ZERO) : BigDecimal.ZERO;
            return new MedicalRecoveryDTO.InvoiceSummary(i.getInvoiceId(), i.getInvoiceCode(), i.getPaymentStatus(), amount, paid, outstanding);
        }).toList();
        List<MedicalRecoveryDTO.InvoiceSummary> netBills = bills.stream()
                .filter(i -> !Set.of(Invoice.REFUNDED, Invoice.REFUND_PENDING).contains(i.status())).toList();
        BigDecimal billed = netBills.stream().map(MedicalRecoveryDTO.InvoiceSummary::billed).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = netBills.stream().map(MedicalRecoveryDTO.InvoiceSummary::paid).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal due = bills.stream().map(MedicalRecoveryDTO.InvoiceSummary::outstanding).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean recovered = horse.getMedicalRecoveredAt() != null && Objects.equals(horse.getMedicalRecoveryCaseId(), c.getCaseId());
        String gate;
        if (!Boolean.TRUE.equals(horse.getIsLocked())) {
            gate = "CLEARED";
        } else if (!recovered) {
            gate = "AWAITING_RECOVERY";
        } else if (scopedInvoices.stream().anyMatch(i -> i.isOpen() && i.getDueDate() != null
                && i.getDueDate().isBefore(java.time.LocalDate.now()))) {
            gate = "MEDICAL_FREEZE";
        } else if (scoped.stream().anyMatch(billing::hasOutstandingBalance)) {
            gate = "WAITING_PAYMENT";
        } else {
            gate = "WAITING_MEDICAL_CLEARANCE";
        }
        return new MedicalRecoveryDTO(horse.getHorseId(), c.getCaseId(), c.getCaseCode(),
                recovered ? horse.getMedicalRecoveredAt() : null, Boolean.TRUE.equals(horse.getIsLocked()), gate,
                c.getOutcome(), billed, paid, due,
                scoped.stream().map(p -> mapper.toDTO(p, true)).toList(), bills);
    }

    private VetCase findCase(String ref) {
        String value = ref == null ? "" : ref.trim();
        if (value.startsWith("#")) value = value.substring(1);
        Optional<VetCase> c = cases.findByCaseCode(value.toUpperCase(Locale.ROOT));
        if (c.isEmpty() && value.matches("[0-9]+")) c = cases.findById(Integer.valueOf(value));
        return c.orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ca khám."));
    }

    private User currentUser() {
        return users.findByUsername(SecurityContextHolder.getContext().getAuthentication().getName())
                .orElseThrow(() -> new AccessDeniedException("Không tìm thấy người dùng."));
    }
}
