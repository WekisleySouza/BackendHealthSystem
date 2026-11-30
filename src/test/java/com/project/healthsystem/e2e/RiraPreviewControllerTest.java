package com.project.healthsystem.e2e;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.healthsystem.controller.AppointmentsController;
import com.project.healthsystem.controller.common.GlobalExceptionHandler;
import com.project.healthsystem.controller.mappers.RiraPreviewMapper;
import com.project.healthsystem.exceptions.NotFoundException;
import com.project.healthsystem.service.*;
import com.project.healthsystem.service.rira.RiraBundleService;
import com.project.healthsystem.service.rira.dto.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitConfig(RiraPreviewControllerTest.Config.class)
@WebAppConfiguration
class RiraPreviewControllerTest {
    @Configuration @EnableWebMvc @EnableWebSecurity @EnableMethodSecurity(proxyTargetClass = true)
    @Import(GlobalExceptionHandler.class)
    static class Config {
        @Bean RiraBundleService rira() { return mock(RiraBundleService.class); }
        @Bean AppointmentsController controller(RiraBundleService rira) {
            return new AppointmentsController(mock(AppointmentService.class), mock(AppointmentStatusHistoryService.class),
                rira, Mappers.getMapper(RiraPreviewMapper.class));
        }
        @Bean SecurityFilterChain filters(HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(a -> a.anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint((request, response, ex) -> response.setStatus(401)))
                .build();
        }
    }
    @Autowired WebApplicationContext context;
    @Autowired RiraBundleService service;
    MockMvc mvc;
    @BeforeEach void setup() {
        reset(service);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }
    RiraGenerationResult result(RiraValidationResult.Status status) {
        var bundle = new ObjectMapper().createObjectNode().put("resourceType", "Bundle").put("type", "document");
        return new RiraGenerationResult(42L, bundle, List.of(), new RiraValidationResult(status,
            RiraValidationResult.PROFILE_VERSION, List.of(new RiraValidationResult.Message(
                RiraValidationResult.Severity.WARNING, "FHIR_VALIDATION", "Bundle.entry", "Mensagem de teste"))));
    }
    @ParameterizedTest @ValueSource(strings = {"ADMIN", "MANAGER"})
    void allowedRolesReceiveDocumentAndNoStore(String role) throws Exception {
        when(service.generatePreview(42L)).thenReturn(result(RiraValidationResult.Status.VALID));
        mvc.perform(get("/appointments/42/rira/preview").with(user("tester").roles(role)))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(content().contentTypeCompatibleWith("application/json"))
            .andExpect(jsonPath("$.appointmentId").value(42))
            .andExpect(jsonPath("$.bundle.resourceType").value("Bundle"))
            .andExpect(jsonPath("$.validation.status").value("VALID"))
            .andExpect(jsonPath("$.validation.messages[0].severity").value("WARNING"))
            .andExpect(jsonPath("$.validation.messages[0].location").value("Bundle.entry"));
        verify(service).generatePreview(42L); verifyNoMoreInteractions(service);
    }
    @ParameterizedTest @ValueSource(strings = {"EMPLOYEE", "PATIENT", "API"})
    void otherRolesAreForbiddenBeforeGeneration(String role) throws Exception {
        mvc.perform(get("/appointments/42/rira/preview").with(user("tester").roles(role)))
            .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }
    @Test void anonymousReceives401() throws Exception {
        mvc.perform(get("/appointments/42/rira/preview")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }
    @Test void missingAppointmentReceives404() throws Exception {
        when(service.generatePreview(42L)).thenThrow(new NotFoundException("Atendimento não encontrado!"));
        mvc.perform(get("/appointments/42/rira/preview").with(user("tester").roles("ADMIN")))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Atendimento não encontrado!"));
    }
    @Test void dataIssuesAre200AndValidationNotRun() throws Exception {
        when(service.generatePreview(42L)).thenReturn(new RiraGenerationResult(42L, null,
            List.of(new RiraGenerationResult.Issue("MISSING_DATA", "performedAt", "Informe a data real de execução."))));
        mvc.perform(get("/appointments/42/rira/preview").with(user("tester").roles("MANAGER")))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.bundle").value(org.hamcrest.Matchers.nullValue()))
            .andExpect(jsonPath("$.issues[0].field").value("performedAt"))
            .andExpect(jsonPath("$.validation.status").value("NOT_RUN"))
            .andExpect(jsonPath("$.validation.profileVersion").value(RiraValidationResult.PROFILE_VERSION));
    }
    @ParameterizedTest @ValueSource(strings = {"INVALID", "INCOMPLETE"})
    void validationProblemsPreserveBundleAndReturn200(String state) throws Exception {
        when(service.generatePreview(42L)).thenReturn(result(RiraValidationResult.Status.valueOf(state)));
        mvc.perform(get("/appointments/42/rira/preview").with(user("tester").roles("ADMIN")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.bundle.resourceType").value("Bundle"))
            .andExpect(jsonPath("$.validation.status").value(state));
    }
    @Test void nonNumericIdReceives400WithoutCallingService() throws Exception {
        mvc.perform(get("/appointments/abc/rira/preview").with(user("tester").roles("ADMIN")))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
