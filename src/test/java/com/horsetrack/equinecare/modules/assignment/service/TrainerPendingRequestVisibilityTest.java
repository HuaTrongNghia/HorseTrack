package com.horsetrack.equinecare.modules.assignment.service;
import com.horsetrack.equinecare.modules.assignment.entity.AssignmentRequest;
import com.horsetrack.equinecare.modules.assignment.repository.AssignmentRequestRepository;
import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.horse.repository.HorseRepository;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrainerPendingRequestVisibilityTest {
    @Test void onlyGroomConfirmationsRemainVisibleInPendingLists() {
        var repo=mock(AssignmentRequestRepository.class);
        var users=mock(UserRepository.class);
        var horses=mock(HorseRepository.class);
        var writer=new AssignmentRequestWriter(repo,users,horses,null,null,null);
        var trainer=AssignmentRequest.builder().requestId(1).requestType("TRAINER_HORSE").status("PENDING")
                .targetUserId(3).horseId(7).createdAt(LocalDateTime.now()).build();
        var groom=AssignmentRequest.builder().requestId(2).requestType("GROOM_ZONE").status("PENDING")
                .targetUserId(3).barnZone("B").createdAt(LocalDateTime.now()).build();
        when(repo.findByStatusAndTargetUserIdOrderByCreatedAtDesc("PENDING",3)).thenReturn(List.of(trainer,groom));
        when(repo.findByStatusOrderByCreatedAtDesc("PENDING")).thenReturn(List.of(trainer,groom));
        when(users.findById(3)).thenReturn(Optional.of(User.builder().userId(3).fullName("Groom").build()));
        assertThat(writer.pendingFor(3)).extracting("requestType").containsExactly("GROOM_ZONE");
        assertThat(writer.allPending()).extracting("requestType").containsExactly("GROOM_ZONE");
    }
}
