package com.horsetrack.equinecare.modules.horse.repository;

import com.horsetrack.equinecare.modules.horse.entity.Stall;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface StallRepository extends JpaRepository<Stall, Integer> {

    @Query("SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END FROM Stall s "
            + "WHERE UPPER(TRIM(s.stallCode)) = UPPER(:code)")
    boolean existsByNormalizedCode(@Param("code") String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Stall s WHERE s.stallId = :stallId AND s.deletedAt IS NULL")
    Optional<Stall> findByIdForUpdate(@Param("stallId") Integer stallId);

    @Query("SELECT CASE WHEN COUNT(h) > 0 THEN true ELSE false END FROM Horse h WHERE h.stall.stallId = :stallId")
    boolean existsByIdAndHorseIsNotNull(@Param("stallId") Integer stallId);

    @Query("SELECT s.stallId FROM Stall s WHERE UPPER(TRIM(s.stallCode)) = UPPER(:code) AND s.deletedAt IS NULL")
    Optional<Integer> findActiveIdByCode(@Param("code") String code);

    @Query("SELECT s FROM Stall s LEFT JOIN FETCH s.horse WHERE s.deletedAt IS NULL")
    java.util.List<Stall> findAllWithHorse();

    // Danh sách khu chuồng đang có (để kiểm tra khu khi phân công Groom)
    @Query("SELECT DISTINCT s.barnZone FROM Stall s WHERE s.deletedAt IS NULL ORDER BY s.barnZone")
    java.util.List<String> findDistinctBarnZones();
}
