package com.horsetrack.equinecare.modules.training.repository;

import com.horsetrack.equinecare.modules.training.entity.TrainingAlert;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface TrainingAlertRepository extends JpaRepository<TrainingAlert, Long> {

    List<TrainingAlert> findBySession_SessionIdInOrderByAlertIdAsc(Collection<Integer> sessionIds);

    List<TrainingAlert> findBySession_SessionIdOrderByAlertIdAsc(Integer sessionId);
}
