package com.horsetrack.equinecare.modules.assignment.service;
import com.horsetrack.equinecare.modules.assignment.entity.AssignmentRequest;
import com.horsetrack.equinecare.modules.auth.service.StaffAssignmentService;
import com.horsetrack.equinecare.modules.horse.service.HorseService;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class RetiredTrainerConfirmationTest {
    AssignmentRequestWriter writer=mock(AssignmentRequestWriter.class);
    HorseService horses=mock(HorseService.class);
    StaffAssignmentService staff=mock(StaffAssignmentService.class);
    AssignmentDecisionService service=new AssignmentDecisionService(writer,horses,staff);
    @Test void staleTrainerRequestCannotBeAccepted() {
        when(writer.requireMine(5)).thenReturn(AssignmentRequest.builder().requestType("TRAINER_HORSE").horseId(7).targetUserId(3).build());
        assertThatThrownBy(()->service.accept(5)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(horses,staff);
    }
    @Test void staleTrainerReleaseCannotBeRejected() {
        when(writer.requireMine(5)).thenReturn(AssignmentRequest.builder().requestType("TRAINER_RELEASE").horseId(7).targetUserId(3).build());
        assertThatThrownBy(()->service.reject(5,"Giu lai")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(horses,staff);
    }
    @Test void groomZoneStillUsesRecipientConfirmation() {
        when(writer.requireMine(5)).thenReturn(AssignmentRequest.builder().requestType("GROOM_ZONE").targetUserId(3).barnZone("B").build());
        service.accept(5);
        verify(staff).applyGroomZone(3,"B");
        verifyNoInteractions(horses);
    }
}
