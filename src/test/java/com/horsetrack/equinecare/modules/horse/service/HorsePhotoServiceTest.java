package com.horsetrack.equinecare.modules.horse.service;

import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.horse.repository.HorsePhotoRepository;
import com.horsetrack.equinecare.modules.nutrition.service.NutritionScope;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class HorsePhotoServiceTest {
    HorseRepository horses = mock(HorseRepository.class);
    HorsePhotoRepository photos = mock(HorsePhotoRepository.class);
    NutritionScope scope = mock(NutritionScope.class);
    HorsePhotoService service = new HorsePhotoService(horses, photos, scope, mock(AuditTrail.class));
    User owner = User.builder().userId(2).roleName("Horse Owner").build();
    Horse horse = Horse.builder().horseId(10).horseName("  Ánh Dương").owner(owner).build();

    private void permittedHorse() {
        when(horses.findById(10)).thenReturn(Optional.of(horse));
        when(scope.currentUser()).thenReturn(owner);
    }

    @Test void validPhotoIsStoredAndServedWithDetectedType() throws Exception {
        permittedHorse();
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", bytes);
        var result = service.upload(10, new MockMultipartFile("photo", "photo.jpg", "image/jpeg", bytes.toByteArray()));
        assertThat(result.photoUrl()).isEqualTo("/api/v1/horses/10/photo");
        assertThat(result.photoInitial()).isEqualTo("Á");
        var captor = org.mockito.ArgumentCaptor.forClass(com.horsetrack.equinecare.modules.horse.entity.HorsePhoto.class);
        verify(photos).save(captor.capture());
        when(photos.findById(10)).thenReturn(Optional.of(captor.getValue()));
        assertThat(service.download(10).mimeType()).isEqualTo("image/png");
        assertThat(service.download(10).content()).isEqualTo(bytes.toByteArray());
    }

    @Test void fakeImageAndOversizedUploadAreRejected() {
        permittedHorse();
        assertThatThrownBy(() -> service.upload(10, new MockMultipartFile("photo", "fake.png", "image/png", "not an image".getBytes())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.upload(10, new MockMultipartFile("photo", new byte[2 * 1024 * 1024 + 1])))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(photos);
    }

    @Test void ownerCannotReplaceAnotherOwnersPhoto() {
        permittedHorse();
        horse.setOwner(User.builder().userId(99).build());
        assertThatThrownBy(() -> service.upload(10, new MockMultipartFile("photo", new byte[]{1})))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(photos);
    }

    @Test void downloadChecksRecordScopeBeforeLoadingImage() {
        permittedHorse();
        doThrow(new AccessDeniedException("Ngoài phạm vi")).when(scope).checkView(owner, horse);
        assertThatThrownBy(() -> service.download(10)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(photos);
    }
}
