package com.horsetrack.equinecare.modules.assignment.service;

import com.horsetrack.equinecare.modules.assignment.entity.AssignmentRequest;
import com.horsetrack.equinecare.modules.assignment.repository.AssignmentRequestRepository;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.entity.Horse;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import com.horsetrack.equinecare.modules.notification.service.*;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RetiredTrainerRequestCreationTest {
    AssignmentRequestRepository repo=mock(AssignmentRequestRepository.class);
    AssignmentRequestWriter writer=new AssignmentRequestWriter(repo,mock(UserRepository.class),mock(HorseRepository.class),
            mock(EmailService.class),mock(AppNotificationService.class),mock(AuditTrail.class));
    User trainer=User.builder().userId(3).fullName("Trainer").build();
    User manager=User.builder().userId(1).build();
    Horse horse=Horse.builder().horseId(7).horseName("Ánh Dương").build();
    void allowLegacyWrite() {
        when(repo.save(any())).thenAnswer(i->{AssignmentRequest r=i.getArgument(0);r.setRequestId(1);return r;});
    }
    @Test void retiredAssignmentWriterCannotCreatePendingTrainerRequest() {
        allowLegacyWrite();
        assertThatThrownBy(()->writer.openTrainerHorse(horse,trainer,null,manager)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repo);
    }
    @Test void retiredReleaseWriterCannotCreatePendingTrainerRequest() {
        allowLegacyWrite();
        assertThatThrownBy(()->writer.openTrainerRelease(horse,trainer,manager)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repo);
    }
}
