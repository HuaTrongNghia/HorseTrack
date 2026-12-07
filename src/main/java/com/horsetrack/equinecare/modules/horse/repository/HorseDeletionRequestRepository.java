package com.horsetrack.equinecare.modules.horse.repository;

import com.horsetrack.equinecare.modules.horse.entity.HorseDeletionRequest;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.*;
import jakarta.persistence.LockModeType;
import java.util.Optional;

public interface HorseDeletionRequestRepository extends JpaRepository<HorseDeletionRequest, Integer> {
    boolean existsByHorseIdAndStatus(Integer horseId, String status);
    @Query("SELECT r.horseId FROM HorseDeletionRequest r WHERE r.requestId = :id")
    Optional<Integer> findHorseIdByRequestId(@Param("id") Integer id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM HorseDeletionRequest r WHERE r.requestId = :id")
    Optional<HorseDeletionRequest> findByIdForUpdate(@Param("id") Integer id);
    @Query("SELECT r FROM HorseDeletionRequest r WHERE (:ownerId IS NULL OR r.ownerId = :ownerId) AND (:status IS NULL OR r.status = :status) ORDER BY r.requestedAt DESC, r.requestId DESC")
    Page<HorseDeletionRequest> search(@Param("ownerId") Integer ownerId, @Param("status") String status, Pageable pageable);
}
