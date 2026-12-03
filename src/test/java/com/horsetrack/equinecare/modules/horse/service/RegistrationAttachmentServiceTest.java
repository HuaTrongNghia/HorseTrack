package com.horsetrack.equinecare.modules.horse.service;

import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.entity.HorseRegistration;
import com.horsetrack.equinecare.modules.horse.entity.RegistrationAttachment;
import com.horsetrack.equinecare.modules.horse.repository.HorseRegistrationRepository;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.horse.repository.RegistrationAttachmentRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class RegistrationAttachmentServiceTest {

    private final RegistrationAttachmentRepository files = mock(RegistrationAttachmentRepository.class);
    private final HorseRegistrationRepository registrations = mock(HorseRegistrationRepository.class);
    private final HorseRepository horses = mock(HorseRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final RegistrationAttachmentService service = new RegistrationAttachmentService(files, registrations, horses, users, null);
    private final User owner = User.builder().userId(10).username("owner").build();
    private final Horse horse = Horse.builder().horseId(7).owner(owner).build();
    private final HorseRegistration rejected = HorseRegistration.builder().registrationId(30).horse(horse).status("REJECTED").build();

    @BeforeEach
    void setup() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("owner", null));
        when(users.findByUsername("owner")).thenReturn(Optional.of(owner));
        when(horses.findByIdForUpdate(7)).thenReturn(Optional.of(horse));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void uploadChecksForRejectionAfterLockingHorse() {
        when(registrations.findFirstByHorse_HorseIdOrderByRegistrationIdDesc(7)).thenReturn(Optional.of(rejected));
        var file = new MockMultipartFile("file", "proof.pdf", "application/pdf", new byte[]{'%', 'P', 'D', 'F'});

        assertThatThrownBy(() -> service.upload(7, file, "OWNERSHIP"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("REJECTED");

        var calls = inOrder(horses, registrations);
        calls.verify(horses).findByIdForUpdate(7);
        calls.verify(registrations).findFirstByHorse_HorseIdOrderByRegistrationIdDesc(7);
        verifyNoInteractions(files);
    }

    @Test
    void deleteChecksForRejectionAfterLockingHorse() {
        var attachment = RegistrationAttachment.builder().attachmentId(41).registration(rejected).build();
        when(files.findById(41)).thenReturn(Optional.of(attachment));

        assertThatThrownBy(() -> service.delete(7, 41))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("REJECTED");

        var calls = inOrder(horses, files);
        calls.verify(horses).findByIdForUpdate(7);
        calls.verify(files).findById(41);
        verify(files, never()).delete(attachment);
    }
}
