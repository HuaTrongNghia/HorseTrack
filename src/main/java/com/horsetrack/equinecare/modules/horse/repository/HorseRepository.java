package com.horsetrack.equinecare.modules.horse.repository;

import com.horsetrack.equinecare.modules.horse.entity.Horse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface HorseRepository extends JpaRepository<Horse, Integer> {

    @Override
    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL AND h.horseId = :id")
    java.util.Optional<Horse> findById(@org.springframework.data.repository.query.Param("id") Integer id);

    @Override
    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL")
    List<Horse> findAll();

    @Override
    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL")
    org.springframework.data.domain.Page<Horse> findAll(org.springframework.data.domain.Pageable pageable);

    @Override
    @org.springframework.data.jpa.repository.Query("SELECT COUNT(h) FROM Horse h WHERE h.deletedAt IS NULL")
    long count();

    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL AND h.isLocked = true AND h.medicalRecoveredAt IS NOT NULL ORDER BY h.horseId")
    List<Horse> findByIsLockedTrueAndMedicalRecoveredAtIsNotNull();

    // QA H3: khóa dòng tới hết transaction để các yêu cầu đồng thời trên cùng ngựa chạy lần lượt
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT e FROM Horse e WHERE e.horseId = :id AND e.deletedAt IS NULL")
    java.util.Optional<Horse> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Integer id);
    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL AND h.owner.userId = :ownerId")
    List<Horse> findByOwnerUserId(Integer ownerId);
    @org.springframework.data.jpa.repository.Query("SELECT COUNT(h) FROM Horse h WHERE h.deletedAt IS NULL AND h.owner.userId = :ownerId")
    long countByOwnerUserId(Integer ownerId);
    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL AND h.isLocked = true")
    List<Horse> findByIsLockedTrue();
    @org.springframework.data.jpa.repository.Query("SELECT CASE WHEN COUNT(h) > 0 THEN true ELSE false END FROM Horse h WHERE h.deletedAt IS NULL AND h.horseName = :horseName AND h.owner.userId = :ownerId")
    boolean existsByHorseNameAndOwner_UserId(String horseName, Integer ownerId);
    
    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL AND h.stall IS NULL")
    org.springframework.data.domain.Page<Horse> findByStallIsNull(org.springframework.data.domain.Pageable pageable);
    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL AND h.stall IS NOT NULL")
    org.springframework.data.domain.Page<Horse> findByStallIsNotNull(org.springframework.data.domain.Pageable pageable);

    // Lọc theo trạng thái hồ sơ mới nhất; ngựa chưa có hồ sơ thì suy ra từ việc đã có chuồng hay chưa
    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL AND (h.latestRegistrationStatus = 'PENDING_REVIEW' " +
            "OR (h.latestRegistrationStatus IS NULL AND h.stall IS NULL))")
    org.springframework.data.domain.Page<Horse> findPendingApproval(org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL AND (h.latestRegistrationStatus = 'APPROVED' " +
            "OR (h.latestRegistrationStatus IS NULL AND h.stall IS NOT NULL))")
    org.springframework.data.domain.Page<Horse> findApproved(org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL AND h.latestRegistrationStatus = 'REJECTED'")
    org.springframework.data.domain.Page<Horse> findRejected(org.springframework.data.domain.Pageable pageable);



    @org.springframework.data.jpa.repository.Query("SELECT COUNT(h) FROM Horse h WHERE h.deletedAt IS NULL AND h.healthStatus = :healthStatus")
    long countByHealthStatus(String healthStatus);

    @org.springframework.data.jpa.repository.Query("SELECT COUNT(h) FROM Horse h WHERE h.deletedAt IS NULL AND (h.latestRegistrationStatus = 'APPROVED' "
            + "OR (h.latestRegistrationStatus IS NULL AND h.stall IS NOT NULL))")
    long countManaged();

    @org.springframework.data.jpa.repository.Query("SELECT COUNT(h) FROM Horse h WHERE h.deletedAt IS NULL AND (h.latestRegistrationStatus = 'APPROVED' "
            + "OR (h.latestRegistrationStatus IS NULL AND h.stall IS NOT NULL)) "
            + "AND h.createdAt >= :from AND h.createdAt < :to")
    long countManagedCreatedBetween(@org.springframework.data.repository.query.Param("from") java.time.LocalDateTime from,
                                    @org.springframework.data.repository.query.Param("to") java.time.LocalDateTime to);

    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL AND h.isLocked = false AND h.stall IS NOT NULL AND h.horseId NOT IN (SELECT tp.horse.horseId FROM TrainingPlan tp WHERE tp.status IN ('PENDING', 'ACTIVE', 'PAUSED'))")
    List<Horse> findAvailableHorses();

    // Phạm vi của Trainer: chỉ ngựa được Club Manager phân công
    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL AND h.assignedTrainer.userId = :trainerId")
    org.springframework.data.domain.Page<Horse> findByAssignedTrainer_UserId(Integer trainerId, org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.Query("SELECT COUNT(h) FROM Horse h WHERE h.deletedAt IS NULL AND h.assignedTrainer.userId = :trainerId")
    long countByAssignedTrainer_UserId(Integer trainerId);

    @org.springframework.data.jpa.repository.Query("SELECT COUNT(h) FROM Horse h WHERE h.deletedAt IS NULL AND h.assignedTrainer.userId = :trainerId AND h.healthStatus = :healthStatus")
    long countByAssignedTrainer_UserIdAndHealthStatus(Integer trainerId, String healthStatus);

    @org.springframework.data.jpa.repository.Query("SELECT h FROM Horse h WHERE h.deletedAt IS NULL AND h.assignedTrainer.userId = :trainerId AND h.isLocked = false " +
            "AND h.horseId NOT IN (SELECT tp.horse.horseId FROM TrainingPlan tp WHERE tp.status IN ('PENDING', 'ACTIVE', 'PAUSED'))")
    List<Horse> findAvailableHorsesForTrainer(Integer trainerId);
}
