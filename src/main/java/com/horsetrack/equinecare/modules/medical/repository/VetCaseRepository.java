package com.horsetrack.equinecare.modules.medical.repository;

import com.horsetrack.equinecare.modules.medical.entity.VetCase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface VetCaseRepository extends JpaRepository<VetCase, Integer> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM VetCase c WHERE c.caseId = :id")
    Optional<VetCase> findByIdForUpdate(@Param("id") Integer id);

    Optional<VetCase> findFirstByHorse_HorseIdAndStatusNotOrderByCaseIdDesc(Integer horseId, String status);

    List<VetCase> findByHorse_HorseIdAndStatusNotIn(Integer horseId, Collection<String> statuses);

    // Ca khám mới nhất trước; reportedById/status null thì bỏ qua
    @Query("SELECT c FROM VetCase c " +
            "WHERE (:status IS NULL OR c.status = :status) " +
            "AND (:reportedById IS NULL OR c.reportedBy.userId = :reportedById) " +
            "ORDER BY c.reportedAt DESC, c.caseId DESC")
    List<VetCase> search(@Param("status") String status, @Param("reportedById") Integer reportedById);

    Optional<VetCase> findByCaseCode(String caseCode);

    // Ca khám còn mở của ngựa theo nguồn (ví dụ SESSION_STOP: dừng buổi tập vì vượt ngưỡng)
    Optional<VetCase> findFirstByHorse_HorseIdAndSourceAndStatusNotInOrderByCaseIdDesc(Integer horseId, String source, Collection<String> statuses);

    @Query("SELECT c FROM VetCase c WHERE c.horse.horseId = :horseId AND c.status NOT IN ('CLOSED','CANCELLED') "
            + "AND (c.source = 'SESSION_STOP' OR EXISTS (SELECT s.sessionId FROM TrainingSession s WHERE s.sessionId = c.trainingDayId AND s.stoppedBy = 'GROOM')) ORDER BY c.caseId DESC")
    List<VetCase> findOpenSessionStops(@Param("horseId") Integer horseId);

    @Query("SELECT c FROM VetCase c WHERE (c.source = 'SESSION_STOP' OR EXISTS (SELECT s.sessionId FROM TrainingSession s WHERE s.sessionId = c.trainingDayId AND s.stoppedBy = 'GROOM')) AND c.trainingDayId IN :ids ORDER BY c.caseId DESC")
    List<VetCase> findSessionStops(@Param("ids") Collection<Integer> ids);
}
