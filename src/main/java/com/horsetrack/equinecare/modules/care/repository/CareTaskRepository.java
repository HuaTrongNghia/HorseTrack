package com.horsetrack.equinecare.modules.care.repository;

import com.horsetrack.equinecare.modules.care.entity.CareTask;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface CareTaskRepository extends JpaRepository<CareTask, Integer> {

    boolean existsByStall_StallIdAndStatusIn(Integer stallId, List<String> statuses);

    @Query("SELECT t.horse.horseId FROM CareTask t WHERE t.taskId = :id")
    Optional<Integer> findHorseIdByTaskId(@Param("id") Integer id);

    @Query("SELECT t.stall.stallId FROM CareTask t WHERE t.taskId = :id")
    Optional<Integer> findStallIdByTaskId(@Param("id") Integer id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM CareTask t WHERE t.stall.stallId = :stallId AND t.taskType = 'CLEAN' "
            + "AND t.horse IS NULL AND t.status IN ('TODO', 'IN_PROGRESS') ORDER BY t.taskId")
    List<CareTask> findOpenStallCleaningForUpdate(@Param("stallId") Integer stallId);

    @Query("SELECT t FROM CareTask t WHERE t.groom.userId = :groomId AND t.taskType = 'CLEAN' "
            + "AND t.horse IS NULL AND t.status IN ('TODO', 'IN_PROGRESS') AND t.taskDate < :date "
            + "ORDER BY t.taskDate, t.scheduledTime, t.taskId")
    List<CareTask> findUnfinishedStallCleaningBefore(@Param("groomId") Integer groomId, @Param("date") LocalDate date);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM CareTask t WHERE t.taskId = :id")
    Optional<CareTask> findByIdForUpdate(@Param("id") Integer id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM CareTask t WHERE t.horse.horseId = :horseId "
            + "AND t.status IN ('TODO', 'IN_PROGRESS') ORDER BY t.taskId")
    List<CareTask> findOpenForUpdate(@Param("horseId") Integer horseId);

    @Query("SELECT t FROM CareTask t WHERE t.horse.horseId = :horseId AND t.status IN ('DONE', 'SKIPPED') "
            + "ORDER BY t.taskDate DESC, t.scheduledTime DESC, t.taskId DESC")
    Page<CareTask> findHistory(@Param("horseId") Integer horseId, Pageable pageable);

    List<CareTask> findByGroom_UserIdAndTaskDateOrderByScheduledTimeAsc(Integer groomId, LocalDate taskDate);

    // Việc chăm sóc của các ngựa HLV phụ trách trong một ngày (HLV theo dõi việc đã giao)
    List<CareTask> findByHorse_AssignedTrainer_UserIdAndTaskDateOrderByScheduledTimeAsc(Integer trainerId, LocalDate taskDate);

    List<CareTask> findByTaskDateOrderByScheduledTimeAsc(LocalDate taskDate);

    // Việc chăm sóc của một ngựa trong ngày (kiểm tra trùng giờ với buổi tập)
    List<CareTask> findByHorse_HorseIdAndTaskDate(Integer horseId, LocalDate taskDate);

    // Việc trễ SLA trong một ngày (đang mở hoặc đã hoàn thành trễ), trừ việc đã hủy
    List<CareTask> findByTaskDateAndWarningNoteIsNotNullAndStatusNotOrderByScheduledTimeAsc(LocalDate taskDate, String status);

    long countByGroom_UserIdAndStatusNot(Integer groomId, String status);

    // Việc cho ăn sinh từ khẩu phần (ghi chú bắt đầu bằng KP-planId-MEAL:)
    List<CareTask> findByHorse_HorseIdAndTaskDateAndTaskType(Integer horseId, LocalDate taskDate, String taskType);

    List<CareTask> findByNotesStartingWithAndStatusAndTaskDateGreaterThanEqual(String notesPrefix, String status, LocalDate fromDate);

    // Việc cho ăn chưa làm từ hôm nay trở về trước (lọc trễ quá hạn ở service)
    List<CareTask> findByTaskTypeAndStatusInAndTaskDateLessThanEqual(String taskType, java.util.Collection<String> statuses, LocalDate taskDate);

    // Việc chăm sóc chưa xong từ hôm nay trở đi của một Groom (chặn đổi / bỏ khu khi còn việc dở)
    long countByGroom_UserIdAndStatusInAndTaskDateGreaterThanEqual(Integer groomId, java.util.Collection<String> statuses, LocalDate fromDate);

    // Việc chưa xong, chưa bị cảnh báo, có ngày làm từ hôm nay trở về trước (lọc giờ trễ ở service)
    List<CareTask> findByStatusInAndWarningNoteIsNullAndTaskDateLessThanEqual(java.util.Collection<String> statuses, LocalDate taskDate);

    // Việc đã bị cảnh báo trễ và vẫn chưa xong
    List<CareTask> findByWarningNoteIsNotNullAndStatusInOrderByTaskDateAscScheduledTimeAsc(java.util.Collection<String> statuses);
}
