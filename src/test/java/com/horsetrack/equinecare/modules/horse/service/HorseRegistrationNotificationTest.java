package com.horsetrack.equinecare.modules.horse.service;

import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.dto.HorseRegistrationRequestDTO;
import com.horsetrack.equinecare.modules.horse.dto.HorseResubmitRequestDTO;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.entity.HorseRegistration;
import com.horsetrack.equinecare.modules.horse.entity.RegistrationAttachment;
import com.horsetrack.equinecare.modules.horse.repository.HorseRegistrationRepository;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.horse.repository.RegistrationAttachmentRepository;
import com.horsetrack.equinecare.modules.notification.service.AppNotificationService;
import com.horsetrack.equinecare.modules.training.repository.TrainingPlanRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HorseRegistrationNotificationTest {

    private final HorseRepository horses = mock(HorseRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final HorseRegistrationRepository registrations = mock(HorseRegistrationRepository.class);
    private final RegistrationAttachmentRepository files = mock(RegistrationAttachmentRepository.class);
    private final AppNotificationService notifications = mock(AppNotificationService.class);
    private final User owner = User.builder().userId(10).roleName("Horse Owner").username("owner")
            .fullName("Nguyễn An").phone("0912345678").build();
    private final User manager = User.builder().userId(20).roleName("Club Manager").build();
    private final Horse horse = Horse.builder().horseId(7).horseName("Ánh Dương").owner(owner).build();
    private final HorseRegistration rejected = HorseRegistration.builder().registrationId(30)
            .registrationCode("REG-0030").horse(horse).owner(owner).status("REJECTED").allowResubmit(true).build();
    private final HorseServiceImpl service = new HorseServiceImpl(horses, users, null, registrations,
            mock(EntityManager.class), null, null, null, mock(TrainingPlanRepository.class), notifications,
            null, null, new RegistrationAttachmentService(files, registrations, horses, users, null),
            null, null, mock(HorsePhotoService.class), null);

    @BeforeEach
    void setup() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "owner", null, List.of(new SimpleGrantedAuthority("Horse Owner"))));
        when(users.findByUsername("owner")).thenReturn(Optional.of(owner));
        when(users.findById(10)).thenReturn(Optional.of(owner));
        when(users.findByRoleNameInAndIsActiveTrue(List.of("Club Manager"))).thenReturn(List.of(manager));
        when(horses.saveAndFlush(any())).thenReturn(horse);
        when(horses.findByIdForUpdate(7)).thenReturn(Optional.of(horse));
        when(registrations.saveAndFlush(any())).thenAnswer(invocation -> {
            HorseRegistration registration = invocation.getArgument(0);
            registration.setRegistrationId(31);
            registration.setRegistrationCode("REG-0031");
            when(registrations.findFirstByHorse_HorseIdOrderByRegistrationIdDesc(7))
                    .thenReturn(Optional.of(registration));
            return registration;
        });
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void newRegistrationNotifiesActiveManagers() {
        HorseRegistrationRequestDTO request = new HorseRegistrationRequestDTO();
        request.setHorseName("Ánh Dương");

        service.registerHorse(request);

        verifyManagerNotification();
    }

    @Test
    void resubmissionKeepsIndependentCopiesOfBothAttachmentTypes() {
        when(registrations.findFirstByHorse_HorseIdOrderByRegistrationIdDesc(7)).thenReturn(Optional.of(rejected));
        RegistrationAttachment ownership = sourceFile(41, "OWNERSHIP");
        RegistrationAttachment health = sourceFile(42, "OTHER");
        when(files.findByRegistration_RegistrationIdInOrderByAttachmentIdAsc(List.of(30))).thenReturn(List.of(ownership, health));
        byte[] ownershipContent = {1, 2};
        byte[] healthContent = {3, 4};
        when(files.findContent(41)).thenReturn(ownershipContent);
        when(files.findContent(42)).thenReturn(healthContent);
        when(files.saveAndFlush(any())).thenAnswer(invocation -> {
            RegistrationAttachment saved = invocation.getArgument(0);
            if (saved.getAttachmentId() == null) {
                saved.setAttachmentId("OWNERSHIP".equals(saved.getDocType()) ? 51 : 52);
            }
            return saved;
        });
        when(files.updateContent(anyInt(), any())).thenReturn(1);

        service.resubmitHorse(7, new HorseResubmitRequestDTO());

        verify(files).updateContent(eq(51), aryEq(ownershipContent));
        verify(files).updateContent(eq(52), aryEq(healthContent));
        verifySavedCopy(ownership, 51);
        verifySavedCopy(health, 52);
        assertThat(rejected.getStatus()).isEqualTo("REJECTED");
        verifyManagerNotification();
    }

    @Test
    void resubmissionRejectsMissingAttachmentBytesBeforeNotifyingManagers() {
        when(registrations.findFirstByHorse_HorseIdOrderByRegistrationIdDesc(7)).thenReturn(Optional.of(rejected));
        when(files.findByRegistration_RegistrationIdInOrderByAttachmentIdAsc(List.of(30)))
                .thenReturn(List.of(sourceFile(41, "OWNERSHIP")));

        assertThatThrownBy(() -> service.resubmitHorse(7, new HorseResubmitRequestDTO()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("41");

        verify(files, never()).saveAndFlush(any());
        verifyNoInteractions(notifications);
    }

    private void verifySavedCopy(RegistrationAttachment source, int copiedId) {
        verify(files, atLeastOnce()).saveAndFlush(argThat(file -> file != source
                && file.getRegistration().getRegistrationId() == 31
                && source.getDocType().equals(file.getDocType())
                && source.getFileName().equals(file.getFileName())
                && source.getMimeType().equals(file.getMimeType())
                && source.getFileSizeKb().equals(file.getFileSizeKb())
                && source.getUploadedAt().equals(file.getUploadedAt())
                && file.getFileUrl().endsWith("/" + copiedId + "/file")
                && Boolean.FALSE.equals(file.getHasProblem())
                && file.getProblemNote() == null));
        assertThat(source.getRegistration()).isSameAs(rejected);
        assertThat(source.getHasProblem()).isTrue();
        assertThat(source.getProblemNote()).isEqualTo("Cần kiểm tra");
        verify(files, never()).updateContent(eq(source.getAttachmentId()), any());
        verify(files, never()).delete(source);
    }

    private void verifyManagerNotification() {
        verify(notifications).pushAll(eq(List.of(manager)), eq("HORSE_REGISTRATION"), anyString(),
                argThat(message -> message.contains("REG-0031") && message.contains("Ánh Dương") && message.contains("Nguyễn An")),
                eq("/manager/registrations/REG-0007"));
    }

    private RegistrationAttachment sourceFile(int id, String type) {
        return RegistrationAttachment.builder().attachmentId(id).registration(rejected).docType(type)
                .fileName(type + ".pdf").fileUrl("/old/" + id).fileSizeKb(3).mimeType("application/pdf")
                .uploadedAt(LocalDateTime.of(2026, 12, 2, 16, 45)).hasProblem(true).problemNote("Cần kiểm tra").build();
    }
}
