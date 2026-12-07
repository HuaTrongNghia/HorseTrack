package com.horsetrack.equinecare.modules.training.controller;

import com.horsetrack.equinecare.common.exception.ConflictException;
import com.horsetrack.equinecare.common.exception.GlobalExceptionHandler;
import com.horsetrack.equinecare.modules.training.service.GroomSessionStopService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GroomStopContractTest {
    @Test void endpointReturnsConflictEnvelopeAndValidatesInput() throws Exception {
        var stop = mock(GroomSessionStopService.class);
        when(stop.stop(eq(7), any())).thenThrow(new ConflictException("HLV đã nhận cảnh báo, chờ HLV quyết định"));
        var mvc = MockMvcBuilders.standaloneSetup(new TrainingExecutionController(null, null, null, stop))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(put("/api/v1/training-sessions/7/groom-stop").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"description":"Ngựa vẫn chưa ổn định","severity":"HIGH"}
                        """))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("HLV đã nhận cảnh báo, chờ HLV quyết định"));
        mvc.perform(put("/api/v1/training-sessions/7/groom-stop").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"description":"x","severity":"INVALID"}
                        """))
                .andExpect(status().isBadRequest());
        verify(stop, times(1)).stop(eq(7), any());
    }
}
