package com.horsetrack.equinecare.modules.tournament.controller;

import com.horsetrack.equinecare.common.exception.GlobalExceptionHandler;
import com.horsetrack.equinecare.modules.tournament.service.RaceProposalService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.Mockito.*;

class OwnerDecisionValidationTest {
    RaceProposalService service=mock(RaceProposalService.class);
    void rejects(String json) throws Exception {
        var mvc=MockMvcBuilders.standaloneSetup(new RaceProposalController(service)).setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(put("/api/v1/race-proposals/7/owner-decision").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.success").value(false));
        verifyNoInteractions(service);
    }
    @Test void unknownActionIsABadRequestRatherThanServerFailure() throws Exception {rejects("{\"action\":\"UNKNOWN\"}");}
    @Test void missingActionIsABadRequest() throws Exception {rejects("{}");}
    @Test void nonpositiveReplacementHorseIsABadRequest() throws Exception {rejects("{\"action\":\"CHANGE\",\"horseId\":0}");}
}
