package com.horsetrack.equinecare.modules.horse.service;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class HorseDeletionGuard {
    // Range locks also protect against new child rows while deletion is being approved.
    private static final String[][] OPEN_WORK = {
            {"giáo án", "Training_Plans", "status NOT IN ('COMPLETED','CANCELLED')"},
            {"ca khám", "Vet_Cases", "status NOT IN ('CLOSED','CANCELLED')"},
            {"phác đồ", "Treatment_Protocols", "state NOT IN ('COMPLETED','CANCELLED','SUPERSEDED')"},
            {"việc chăm sóc", "Daily_Tasks", "status IN ('TODO','IN_PROGRESS')"},
            {"khẩu phần", "Nutrition_Plans", "(status IS NULL OR status = 'ACTIVE') AND end_date >= ?2"},
            {"yêu cầu phân công", "Assignment_Requests", "status = 'PENDING'"},
            {"đổi khẩu phần", "Diet_Change_Requests", "status = 'PENDING'"},
            {"lịch tiêm phòng", "Vaccinations", "status IN ('SCHEDULED','POSTPONED')"},
            {"thi đấu", "Competition_Entries", "registration_status IN ('WAITLISTED','WAITING_TRAINER','OWNER_REVIEW','WAITING_VET_EXAM','WAITING_PAYMENT','REGISTERED') OR complaint_status = 'PENDING'"},
            {"hóa đơn chưa thanh toán", "Invoices", "payment_status IN ('UNPAID','OVERDUE','PARTIALLY_PAID')"}
    };
    private final EntityManager entityManager;

    public void assertDeletable(Integer horseId) {
        // BR_F1_11: Chặn xóa khi còn lịch tập, chăm sóc, điều trị, thi đấu hoặc nghĩa vụ chưa hoàn tất.
        List<String> blockers = new ArrayList<>();
        for (String[] rule : OPEN_WORK) {
            var query = entityManager.createNativeQuery("SELECT COUNT(*) FROM " + rule[1]
                            + " WITH (UPDLOCK,HOLDLOCK) WHERE horse_id = ?1 AND (" + rule[2] + ")")
                    .setParameter(1, horseId);
            if (rule[2].contains("?2")) query.setParameter(2, java.time.LocalDate.now());
            Number count = (Number) query.getSingleResult();
            if (count.longValue() > 0) blockers.add(rule[0]);
        }
        Number sessions = (Number) entityManager.createNativeQuery("SELECT COUNT(*) FROM Training_Sessions s WITH (UPDLOCK,HOLDLOCK) "
                        + "JOIN Training_Plans p ON p.plan_id = s.plan_id WHERE p.horse_id = ?1 "
                        + "AND s.status IN ('PENDING','CONFIRMED','IN_PROGRESS','PAUSED_PENDING_TRAINER','WAITING_VET')")
                .setParameter(1, horseId).getSingleResult();
        if (sessions.longValue() > 0) blockers.add("buổi tập");
        if (!blockers.isEmpty()) throw new IllegalArgumentException("Không thể xóa ngựa khi còn: " + String.join(", ", blockers) + ".");
    }
}
