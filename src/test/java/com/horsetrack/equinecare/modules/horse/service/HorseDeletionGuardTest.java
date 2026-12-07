package com.horsetrack.equinecare.modules.horse.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HorseDeletionGuardTest {
    @Test void paidHistoryDoesNotBlockButEachOpenActivityAndUnpaidInvoiceDoes() {
        for (String blocked : List.of("Training_Plans", "Vet_Cases", "Treatment_Protocols", "Daily_Tasks", "Nutrition_Plans",
                "Assignment_Requests", "Diet_Change_Requests", "Vaccinations", "Competition_Entries", "Invoices", "Training_Sessions", "none")) {
            EntityManager em = mock(EntityManager.class);
            List<String> checked = new ArrayList<>();
            when(em.createNativeQuery(anyString())).thenAnswer(inv -> {
                String sql = inv.getArgument(0);
                checked.add(sql);
                Query query = mock(Query.class);
                when(query.setParameter(anyInt(), any())).thenReturn(query);
                when(query.getSingleResult()).thenReturn(sql.contains("FROM " + blocked + " ") ? 1L : 0L);
                return query;
            });
            HorseDeletionGuard guard = new HorseDeletionGuard(em);
            if (blocked.equals("none")) assertThatCode(() -> guard.assertDeletable(10)).doesNotThrowAnyException();
            else assertThatIllegalArgumentException().isThrownBy(() -> guard.assertDeletable(10));
            assertThat(checked).allMatch(sql -> sql.contains("UPDLOCK,HOLDLOCK"));
            assertThat(checked).anyMatch(sql -> sql.contains("'UNPAID','OVERDUE','PARTIALLY_PAID'"));
            assertThat(checked).anyMatch(sql -> sql.contains("'WAITING_VET'"));
        }
    }
}
