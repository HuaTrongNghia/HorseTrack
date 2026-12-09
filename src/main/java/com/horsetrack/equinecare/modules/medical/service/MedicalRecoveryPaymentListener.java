package com.horsetrack.equinecare.modules.medical.service;

import com.horsetrack.equinecare.modules.finance.event.ProtocolPaymentSettledEvent;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@Slf4j
public class MedicalRecoveryPaymentListener {
    private final MedicalRecoveryService recovery;
    private final HorseRepository horses;

    // Payment is committed before taking a horse lock, avoiding invoice/horse lock inversion.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPaid(ProtocolPaymentSettledEvent event) {
        try {
            recovery.afterPayment(event);
        } catch (RuntimeException ex) {
            log.warn("Recovery clearance retry scheduled for protocol {}", event.protocolId(), ex);
        }
    }

    @Scheduled(fixedDelay = 60000)
    public void retryPendingClearance() {
        for (var horse : horses.findByIsLockedTrueAndMedicalRecoveredAtIsNotNull()) {
            try {
                recovery.retryClear(horse.getHorseId());
            } catch (RuntimeException ex) {
                log.warn("Recovery clearance pending for horse {}", horse.getHorseId(), ex);
            }
        }
    }
}
