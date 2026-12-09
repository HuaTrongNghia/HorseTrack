package com.horsetrack.equinecare.modules.medical.service;

import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.medical.dto.MedicalRecordCreateRequestDTO;
import com.horsetrack.equinecare.modules.medical.dto.VetLockRequestDTO;
import com.horsetrack.equinecare.modules.medical.entity.MedicalRecord;
import com.horsetrack.equinecare.modules.medical.repository.MedicalRecordRepository;
import com.horsetrack.equinecare.modules.medical.service.impl.MedicalRecordServiceImpl;
import com.horsetrack.equinecare.modules.training.service.TrainingLockHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class MedicalHorseLockTest {

    private final Horse horse = Horse.builder().horseId(10).horseName("Horse").isLocked(false).build();
    private final HorseRepository horses = mock(HorseRepository.class);
    private final TrainingLockHandler handler = mock(TrainingLockHandler.class);
    private final AuditTrail audit = mock(AuditTrail.class);
    private final HorseConditionNotifier notifier = mock(HorseConditionNotifier.class);
    private final MedicalRecoveryService recovery = mock(MedicalRecoveryService.class);
    private final MedicalService service = new MedicalService(horses, recovery, null, null, null, null, null,
            handler, audit, null, null, notifier, null, null, null, null);

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("vet", null));
        when(horses.findById(10)).thenReturn(Optional.of(horse));
        when(horses.findByIdForUpdate(10)).thenReturn(Optional.of(horse));
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void directVetLockSerializesWithRaceHorseChangesBeforeWithdrawal() throws Exception {
        var request = new VetLockRequestDTO();
        request.setHorseId(10);
        request.setReason("Injury");

        service.applyVetLock(request);

        var order = inOrder(horses, handler);
        order.verify(horses).findByIdForUpdate(10);
        order.verify(horses).save(horse);
        order.verify(handler).onHorseLocked(horse, "Injury");
        assertEquals("INJURED", horse.getHealthStatus());
    }

    @Test
    void directVetUnlockDelegatesToSharedClearance() throws Exception {
        horse.setIsLocked(true);

        service.releaseVetLock(10);

        verify(recovery).release(10);
    }

    @Test
    void medicalRecordLockSerializesWithRaceHorseChangesBeforeWithdrawal() {
        var records = mock(MedicalRecordRepository.class);
        var users = mock(UserRepository.class);
        when(records.save(any(MedicalRecord.class))).thenAnswer(call -> call.getArgument(0));
        when(users.findByUsername("vet")).thenReturn(Optional.of(User.builder().userId(12).build()));
        var recordsService = new MedicalRecordServiceImpl(mock(com.horsetrack.equinecare.modules.medical.service.MedicalRecoveryService.class), records, null, null, horses, users, null, null,
                handler, audit, notifier);
        var request = new MedicalRecordCreateRequestDTO();
        request.setHorseId(10);
        request.setDiagnosis("Injury");
        request.setIsLockoutOrdered(true);

        horse.setMedicalRecoveredAt(java.time.LocalDateTime.now().minusDays(1));
        horse.setMedicalRecoveryCaseId(3);
        recordsService.createMedicalRecord(request);
        org.junit.jupiter.api.Assertions.assertNull(horse.getMedicalRecoveredAt());
        org.junit.jupiter.api.Assertions.assertNull(horse.getMedicalRecoveryCaseId());

        var order = inOrder(horses, handler);
        order.verify(horses).findByIdForUpdate(10);
        order.verify(horses).save(horse);
        order.verify(handler).onHorseLocked(horse, "Chỉ định khóa tập trong bệnh án: Injury");
        assertEquals("INJURED", horse.getHealthStatus());
    }

    @Test
    void medicalRecordRecoveryUsesSharedClearance() {
        horse.setIsLocked(true);
        var records = mock(MedicalRecordRepository.class);
        var record = MedicalRecord.builder().horse(horse).isLockoutOrdered(true).build();
        when(records.findById(5)).thenReturn(Optional.of(record));
        var recordsService = new MedicalRecordServiceImpl(recovery, records, null, null, horses, null, null, null,
                handler, audit, notifier);
        recordsService.confirmRecovery(5);
        verify(recovery).release(10);
        verify(handler, never()).onHorseUnlocked(any());
    }
}
