package com.horsetrack.equinecare.modules.nutrition.controller;

import com.horsetrack.equinecare.common.exception.GlobalExceptionHandler;
import com.horsetrack.equinecare.modules.nutrition.service.StallService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import com.horsetrack.equinecare.modules.nutrition.dto.StallCreateRequestDTO;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class StallCreateControllerTest {
    @AfterEach
    void cleanup() { SecurityContextHolder.clearContext(); }

    @Configuration
    @EnableMethodSecurity
    static class MethodSecurityConfig {
        @Bean StallService stalls() { return mock(StallService.class); }
        @Bean StallController controller(StallService service) { return new StallController(service); }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Groom", "Trainer", "Head Trainer", "Horse Owner", "Veterinarian", "Warehouse Manager"})
    void deniesOtherRoles(String role) {
        try (var context = new AnnotationConfigApplicationContext(MethodSecurityConfig.class)) {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    "user", null, List.of(new SimpleGrantedAuthority(role))));
            assertThatThrownBy(() -> context.getBean(StallController.class)
                    .createStall(new StallCreateRequestDTO("A-05", "A", null)))
                    .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
            assertThatThrownBy(() -> context.getBean(StallController.class).deleteStall("9"))
                    .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
            verifyNoInteractions(context.getBean(StallService.class));
        }
    }

    @Test
    void permitsClubManagerThroughMethodSecurity() throws Exception {
        try (var context = new AnnotationConfigApplicationContext(MethodSecurityConfig.class)) {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    "manager", null, List.of(new SimpleGrantedAuthority("Club Manager"))));
            context.getBean(StallController.class).createStall(new StallCreateRequestDTO("A-05", "A", null));
            verify(context.getBean(StallService.class)).createStall(any());
            MockMvcBuilders.standaloneSetup(context.getBean(StallController.class)).build()
                    .perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/stalls/9"))
                    .andExpect(status().isOk());
            verify(context.getBean(StallService.class)).deleteStall("9");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"stallCode\":\" \",\"barnZone\":\"A\"}",
            "{\"stallCode\":\"A-05\",\"barnZone\":\" \"}",
            "{\"stallCode\":\"A-05\",\"barnZone\":\"A\",\"monthlyBaseFee\":-1}",
            "{\"stallCode\":\"A-05\",\"barnZone\":\"A\",\"monthlyBaseFee\":0.001}",
            "{\"stallCode\":\"A-05\",\"barnZone\":\"A\",\"monthlyBaseFee\":10000000000}",
            "{\"stallCode\":\"123456789012345678901\",\"barnZone\":\"A\"}",
            "{\"stallCode\":\"A-05\",\"barnZone\":\"A\\nB\"}"
    })
    void rejectsInvalidInput(String json) throws Exception {
        var service = mock(StallService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new StallController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/v1/stalls").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void acceptsCreateRequest() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new StallController(mock(StallService.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/v1/stalls").contentType(MediaType.APPLICATION_JSON)
                .content("{\"stallCode\":\"A-05\",\"barnZone\":\"A\",\"monthlyBaseFee\":1000000}"))
                .andExpect(status().isCreated());
    }
}
