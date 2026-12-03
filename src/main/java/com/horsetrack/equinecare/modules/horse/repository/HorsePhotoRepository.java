package com.horsetrack.equinecare.modules.horse.repository;

import com.horsetrack.equinecare.modules.horse.entity.HorsePhoto;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HorsePhotoRepository extends JpaRepository<HorsePhoto, Integer> {
}
