package com.horsetrack.equinecare.modules.horse.controller;

import com.horsetrack.equinecare.modules.horse.dto.*;
import com.horsetrack.equinecare.modules.horse.service.*;
import com.horsetrack.equinecare.modules.training.service.TrainingPlanService;
import org.junit.jupiter.api.*;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class HorseRegistrationControllerTest {
    HorseService horses = mock(HorseService.class);
    HorsePhotoService photos = mock(HorsePhotoService.class);
    MockMvc mvc;
    String registration = """
            {"horseName":"Ánh Dương","dob":"2020-01-01","gender":"Mare","weightKg":400,"color":"Nâu"}
            """;

    @BeforeEach void setup() {
        mvc = MockMvcBuilders.standaloneSetup(new HorseController(horses, mock(TrainingPlanService.class),
                mock(HorseCleanupService.class), photos)).build();
        when(horses.registerHorse(any())).thenAnswer(i -> {
            HorseRegistrationRequestDTO input = i.getArgument(0);
            return HorseResponseDTO.builder().horseId(10).horseName(input.getHorseName()).color(input.getColor()).build();
        });
    }

    @Test void legacyJsonRegistrationKeepsHorseColorWithoutPhoto() throws Exception {
        mvc.perform(post("/api/v1/horses/register").contentType(MediaType.APPLICATION_JSON).content(registration))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.color").value("Nâu"));
        verifyNoInteractions(photos);
    }

    @Test void multipartRegistrationWithoutOptionalPhotoStillWorks() throws Exception {
        mvc.perform(multipart("/api/v1/horses/register").file(new MockMultipartFile("registration", "", "application/json", registration.getBytes(java.nio.charset.StandardCharsets.UTF_8))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.color").value("Nâu"));
        verifyNoInteractions(photos);
    }

    @Test void multipartPhotoIsAttachedToTheNewHorse() throws Exception {
        var file = new MockMultipartFile("photo", "horse.png", "image/png", new byte[]{1, 2});
        when(photos.upload(eq(10), any())).thenReturn(new HorsePhotoService.PhotoInfo("/api/v1/horses/10/photo", "Á"));
        mvc.perform(multipart("/api/v1/horses/register").file(new MockMultipartFile("registration", "", "application/json", registration.getBytes(java.nio.charset.StandardCharsets.UTF_8))).file(file))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.photoUrl").value("/api/v1/horses/10/photo"));
    }
}
