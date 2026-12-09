package com.horsetrack.equinecare.modules.medical.service;

import com.horsetrack.equinecare.common.exception.ConflictException;
import com.horsetrack.equinecare.modules.horse.dto.HorseUpdateRequestDTO;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.horse.service.*;
import com.horsetrack.equinecare.modules.training.service.TrainingLockHandler;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.mockito.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class HorseUnlockClearanceTest {
    @Mock HorseRepository horses;
    @Mock HorseAccessGuard access;
    @Mock EntityManager em;
    @Mock MedicalRecoveryService recovery;
    @Mock TrainingLockHandler training;
    @InjectMocks HorseServiceImpl service;

    @Test void genericHorseUpdateCannotBypassMedicalClearance() throws Exception {
        try (var mocks = MockitoAnnotations.openMocks(this)) {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("vet", null,
                    List.of(new SimpleGrantedAuthority("Veterinarian"))));
            var horse = Horse.builder().horseId(10).isLocked(true).build();
            when(horses.findByIdForUpdate(10)).thenReturn(Optional.of(horse));
            doThrow(new ConflictException("Ca còn công nợ")).when(recovery).release(10);
            var request = new HorseUpdateRequestDTO(); request.setIsLocked(false);
            assertThatThrownBy(() -> service.updateHorse(10, request)).isInstanceOf(ConflictException.class);
            assertThat(horse.getIsLocked()).isTrue();
            verify(training, never()).onHorseUnlocked(any());
        } finally { SecurityContextHolder.clearContext(); }
    }
}
