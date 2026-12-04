package com.horsetrack.equinecare.modules.horse.service;

import com.horsetrack.equinecare.modules.horse.entity.Horse;
import java.util.List;

public interface HorseService {
    java.util.List<com.horsetrack.equinecare.modules.horse.dto.HorseResponseDTO> getMyHorses(Integer ownerId);
    void lockHorseTraining(Integer horseId, String reason);
    com.horsetrack.equinecare.modules.horse.dto.HorseResponseDTO registerHorse(com.horsetrack.equinecare.modules.horse.dto.HorseRegistrationRequestDTO request);
    
    org.springframework.data.domain.Page<com.horsetrack.equinecare.modules.horse.dto.HorseResponseDTO> getAllHorses(int page, int size, String status);
    com.horsetrack.equinecare.modules.horse.dto.HorseResponseDTO getHorseDetail(Integer horseId);

    // Club Manager phân công trực tiếp, có hiệu lực ngay.
    com.horsetrack.equinecare.modules.horse.dto.HorseResponseDTO assignTrainer(Integer horseId, com.horsetrack.equinecare.modules.horse.dto.HorseAssignTrainerRequestDTO request);

    com.horsetrack.equinecare.modules.horse.dto.HorseResponseDTO unassignTrainer(Integer horseId);

    // Chỉ giữ tương thích nội bộ; các thao tác xác nhận HLV cũ bị từ chối.
    com.horsetrack.equinecare.modules.horse.dto.HorseResponseDTO applyTrainerAssignment(Integer horseId, Integer trainerId);

    com.horsetrack.equinecare.modules.horse.dto.HorseResponseDTO applyTrainerRelease(Integer horseId);
    com.horsetrack.equinecare.modules.horse.dto.HorseResponseDTO approveHorse(Integer horseId, com.horsetrack.equinecare.modules.horse.dto.HorseApprovalRequestDTO request);
    com.horsetrack.equinecare.modules.horse.dto.HorseResponseDTO updateHorse(Integer horseId, com.horsetrack.equinecare.modules.horse.dto.HorseUpdateRequestDTO request);
    com.horsetrack.equinecare.modules.horse.dto.HorseResponseDTO rejectHorse(Integer horseId, com.horsetrack.equinecare.modules.horse.dto.HorseRejectRequestDTO request);
    com.horsetrack.equinecare.modules.horse.dto.HorseResponseDTO resubmitHorse(Integer horseId, com.horsetrack.equinecare.modules.horse.dto.HorseResubmitRequestDTO request);
    java.util.List<com.horsetrack.equinecare.modules.horse.dto.RegistrationHistoryDTO> getRegistrationHistory(Integer horseId);
}
