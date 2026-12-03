package com.horsetrack.equinecare.modules.auth.service;

import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.notification.entity.AppNotification;
import com.horsetrack.equinecare.modules.notification.repository.AppNotificationRepository;
import com.horsetrack.equinecare.modules.notification.service.*;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StaffEmailFailureTest {
    @Test void failureAfterHttpTimeoutStillCreatesManagerNotification() {
        var users = mock(UserRepository.class);
        var mail = mock(EmailService.class);
        var store = mock(AppNotificationRepository.class);
        List<AppNotification> saved = new ArrayList<>();
        when(store.save(any())).thenAnswer(i -> { AppNotification n = i.getArgument(0); saved.add(n); return n; });
        when(users.findByRoleNameInAndIsActiveTrue(anyList())).thenReturn(List.of(User.builder().userId(1).roleName("Club Manager").build()));
        var service = new StaffAccountService(users, mock(PasswordEncoder.class), mail, mock(EmailDomainVerifier.class),
                mock(EmailLogService.class), new AppNotificationService(store, users), mock(AuditTrail.class));
        ReflectionTestUtils.setField(service, "confirmUrl", "http://localhost/confirm");
        var pending = new CompletableFuture<Void>();
        when(mail.sendStaffAccount(any(), any(), any(), any(), any(), any(), any(), anyLong())).thenReturn(pending);
        when(mail.await(any())).thenReturn(EmailService.Delivery.PENDING);
        User staff = User.builder().userId(4).email("missing@gmail.com").username("staff").fullName("Nhân viên").roleName("Groom").build();
        assertThat(service.sendAccountEmail(new StaffAccountService.CreatedStaff(staff, "secret", "token"))).isEqualTo(EmailService.Delivery.PENDING);
        pending.completeExceptionally(new IllegalStateException("SMTP rejected recipient"));
        assertThat(saved).hasSize(1);
        assertThat(saved.getFirst().getUserId()).isEqualTo(1);
        assertThat(saved.getFirst().getPurpose()).isEqualTo("STAFF_EMAIL_FAILED");
        assertThat(saved.getFirst().getMessage()).contains("missing@gmail.com");
    }
}
