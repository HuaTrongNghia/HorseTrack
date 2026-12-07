package com.horsetrack.equinecare.modules.training.repository;

import com.horsetrack.equinecare.modules.training.entity.TrainingPlanAdjustment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface TrainingPlanAdjustmentRepository extends JpaRepository<TrainingPlanAdjustment, Long> {

    List<TrainingPlanAdjustment> findBySession_SessionIdInOrderByAdjustmentIdAsc(Collection<Integer> sessionIds);
}
