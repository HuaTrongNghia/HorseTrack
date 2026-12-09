package com.horsetrack.equinecare.modules.medical.service;

import com.horsetrack.equinecare.modules.finance.event.ProtocolPaymentSettledEvent;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MedicalRecoveryPaymentListenerTest {
    @Test void aFailedClearanceCannotFailAnAlreadyCommittedPayment() {
        var recovery = mock(MedicalRecoveryService.class);
        var listener = new MedicalRecoveryPaymentListener(recovery, null);
        var event = new ProtocolPaymentSettledEvent(12);
        doThrow(new org.springframework.dao.CannotAcquireLockException("transient")).when(recovery).afterPayment(event);
        assertThatCode(() -> listener.onPaid(event)).doesNotThrowAnyException();
    }

    @Test void periodicRetryRechecksPendingRecoveriesIndependently() {
        var recovery = mock(MedicalRecoveryService.class);
        var horses = mock(HorseRepository.class);
        when(horses.findByIsLockedTrueAndMedicalRecoveredAtIsNotNull())
                .thenReturn(List.of(Horse.builder().horseId(1).build(), Horse.builder().horseId(2).build()));
        doThrow(new org.springframework.dao.CannotAcquireLockException("transient")).when(recovery).retryClear(1);
        new MedicalRecoveryPaymentListener(recovery, horses).retryPendingClearance();
        verify(recovery).retryClear(1);
        verify(recovery).retryClear(2);
    }
}
