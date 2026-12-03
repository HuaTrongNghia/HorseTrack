package com.horsetrack.equinecare.modules.notification.service;

import com.horsetrack.equinecare.common.exception.GlobalExceptionHandler;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.notification.controller.AppNotificationController;
import com.horsetrack.equinecare.modules.notification.entity.AppNotification;
import com.horsetrack.equinecare.modules.notification.repository.AppNotificationRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AppNotificationTest {

    private final AppNotificationRepository repository = mock(AppNotificationRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final AppNotificationService service = new AppNotificationService(repository, users);
    private final User user = User.builder().userId(10).username("owner").build();
    private final String message = "Lý do từ chối hồ sơ\n".repeat(100);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("owner", null));
        when(users.findByUsername("owner")).thenReturn(Optional.of(user));
        mvc = MockMvcBuilders.standaloneSetup(new AppNotificationController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void pushPreservesLongMultilineMessage() {
        service.push(user, "HORSE_REGISTRATION", "Kết quả", message);

        ArgumentCaptor<AppNotification> saved = ArgumentCaptor.forClass(AppNotification.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getMessage()).isEqualTo(message);
    }

    @Test
    void detailReturnsCompleteNotificationForRecipient() throws Exception {
        when(repository.findById(21L)).thenReturn(Optional.of(notification(10)));

        mvc.perform(get("/api/v1/notifications/21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(21))
                .andExpect(jsonPath("$.data.message").value(message))
                .andExpect(jsonPath("$.data.title").value("Kết quả"))
                .andExpect(jsonPath("$.data.purpose").value("HORSE_REGISTRATION"))
                .andExpect(jsonPath("$.data.link").value("/owner/registrations"))
                .andExpect(jsonPath("$.data.createdAt").value("03/12/2026 12:30"))
                .andExpect(jsonPath("$.data.read").value(false));
    }

    @Test
    void detailHidesAnotherRecipientsNotification() throws Exception {
        when(repository.findById(21L)).thenReturn(Optional.of(notification(99)));

        mvc.perform(get("/api/v1/notifications/21"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    private AppNotification notification(int recipientId) {
        return AppNotification.builder().notificationId(21L).userId(recipientId)
                .title("Kết quả").message(message).purpose("HORSE_REGISTRATION").link("/owner/registrations")
                .createdAt(LocalDateTime.of(2026, 12, 3, 12, 30)).build();
    }
}
