package com.project.healthsystem.e2e;

import com.fasterxml.jackson.databind.*;
import com.project.healthsystem.config.*;
import com.project.healthsystem.controller.AppointmentsController;
import com.project.healthsystem.controller.common.GlobalExceptionHandler;
import com.project.healthsystem.controller.mappers.RiraPreviewMapper;
import com.project.healthsystem.model.*;
import com.project.healthsystem.repository.*;
import com.project.healthsystem.service.rira.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real RIRA pipeline and HTTP/method security; persistence and JWT verification are outside this test. */
@SpringJUnitConfig(RiraPreviewFlowTest.Config.class)
@WebAppConfiguration
class RiraPreviewFlowTest {
    @Configuration @EnableWebMvc @EnableWebSecurity @EnableMethodSecurity(proxyTargetClass = true)
    @Import({GlobalExceptionHandler.class, RiraValidationConfig.class, RiraCodeMapper.class,
        RiraReadinessValidator.class, RiraBundleGenerator.class, RiraBundleValidator.class, RiraBundleService.class})
    static class Config {
        @Bean ObjectMapper mapper() { return new ObjectMapper(); }
        @Bean RiraProperties properties() { return new RiraProperties(); }
        @Bean AppointmentRepository appointments() { return mock(AppointmentRepository.class); }
        @Bean AppointmentStatusHistoryRepository histories() { return mock(AppointmentStatusHistoryRepository.class); }
        @Bean AppointmentsController controller(RiraBundleService service) {
            // Dependencies for unrelated routes are unused; every component in the RIRA path is real.
            return new AppointmentsController(null, null, service, Mappers.getMapper(RiraPreviewMapper.class));
        }
        @Bean SecurityFilterChain filters(HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(a -> a.anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint((request, response, ex) -> response.setStatus(401)))
                .build();
        }
    }
    @Autowired WebApplicationContext context;
    @Autowired AppointmentRepository appointments;
    @Autowired AppointmentStatusHistoryRepository histories;
    @Autowired RiraProperties properties;
    @Autowired ObjectMapper json;
    MockMvc mvc;
    Appointment appointment;
    AppointmentStatusHistory event;

    @BeforeEach void setup() throws Exception {
        reset(appointments, histories);
        JsonNode f = fixture("appointment-synthetic.json");
        properties.setRequesterIdentifier(f.path("requesterIdentifier").asText());
        properties.setZoneId("America/Sao_Paulo");
        appointment = new Appointment(); appointment.setId(f.path("appointmentId").asLong());
        appointment.setStatus(Status.SCHEDULED); appointment.setPriorit(Priority.PRIORITY);
        appointment.setRequestCharacter(RequestCharacter.ELECTIVE); appointment.setCareModality(CareModality.AMBULATORY);
        var person = new Person(); person.setCpf(f.path("patientCpf").asText());
        var patient = new Patient(); patient.setPerson(person); appointment.setPatient(patient);
        var procedure = new ServiceType(); procedure.setSigtapCode(f.path("procedureCode").asText()); appointment.setServiceType(procedure);
        appointment.setRequestingInstituition(institution(f.path("requestingCnes").asText()));
        appointment.setRegulatingInstituition(institution(f.path("regulatingCnes").asText()));
        appointment.setAuthorInstituition(institution(f.path("authorCnes").asText()));
        appointment.setExecutingInstituition(institution(f.path("executingCnes").asText()));
        appointment.setExecutingCbo(f.path("executingCbo").asText());
        appointment.setClinicalReasonSystem(f.path("clinicalReasonSystem").asText());
        appointment.setClinicalReasonCode(f.path("clinicalReasonCode").asText());
        appointment.setRequestedAt(LocalDateTime.parse(f.path("requestedAt").asText()));
        appointment.setScheduledAt(LocalDateTime.parse(f.path("scheduledAt").asText()));
        appointment.setScheduledEndAt(LocalDateTime.parse(f.path("scheduledEndAt").asText()));
        appointment.setPerformedAt(LocalDateTime.parse(f.path("performedAt").asText()));
        event = new AppointmentStatusHistory(); event.setAppointment(appointment); event.setNewStatus(Status.SCHEDULED);
        event.setOccurredAt(appointment.getRequestedAt()); event.setRecordedAt(appointment.getRequestedAt());
        when(appointments.findRiraById(42L)).thenReturn(Optional.of(appointment));
        when(histories.findByAppointmentIdOrderByRecordedAtDescIdDesc(42L)).thenReturn(List.of(event));
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }
    @AfterEach void onlyReadsAreAllowed() {
        verify(appointments, atMostOnce()).findRiraById(42L);
        verify(histories, atMostOnce()).findByAppointmentIdOrderByRecordedAtDescIdDesc(42L);
        verifyNoMoreInteractions(appointments, histories);
    }
    Instituition institution(String cnes) { var i = new Instituition(); i.setCnes(cnes); return i; }
    JsonNode fixture(String file) throws Exception {
        try (var input = new ClassPathResource("rira/" + file).getInputStream()) { return json.readTree(input); }
    }
    JsonNode preview() throws Exception {
        String body = mvc.perform(get("/appointments/42/rira/preview").with(user("synthetic-admin").roles("ADMIN")))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(content().contentTypeCompatibleWith("application/json"))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body);
    }
    @Test void completePipelineGeneratesValidDocumentAndSyntheticExample() throws Exception {
        appointment.getPatient().setConditions(List.of());
        var response = preview();
        assertEquals("VALID", response.at("/validation/status").asText(), response.toString());
        var entries = response.at("/bundle/entry");
        var reason = entries.get(3);
        assertEquals("Condition", reason.at("/resource/resourceType").asText());
        assertEquals(appointment.getClinicalReasonCode(), reason.at("/resource/code/coding/0/code").asText());
        for (int index : List.of(1, 2)) {
            assertEquals(reason.required("fullUrl").asText(), entries.get(index).at("/resource/reasonReference/0/reference").asText());
        }
        assertEquals("document", response.at("/bundle/type").asText());
        assertTrue(response.path("issues").isEmpty());
        assertEquals("0000001", response.at("/bundle/entry/0/resource/author/0/identifier/value").asText());
        assertEquals("0000002", response.at("/bundle/entry/2/resource/requester/identifier/value").asText());
        assertEquals("0000004", response.at("/bundle/entry/2/resource/performer/0/identifier/value").asText());
        assertEquals(Status.SCHEDULED, appointment.getStatus());
        assertEquals("0404010032", appointment.getServiceType().getSigtapCode());
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/rira-preview-valid.json"), json.writerWithDefaultPrettyPrinter().writeValueAsString(response));
    }
    @Test void pendingPreviewValidatesWithStoredEventInstitution() throws Exception {
        appointment.setStatus(Status.PENDING_SCHEDULING);
        event.setNewStatus(Status.PENDING_SCHEDULING);
        event.setStatusChangeCnes("0000007");
        var response = preview();
        assertEquals("VALID", response.at("/validation/status").asText(), response.toString());
        assertEquals("0000007", response.at("/bundle/entry/0/resource/event/0/detail/0/identifier/value").asText());
    }

    @Test void missingExecutionDateMatchesDocumentedResponseExactly() throws Exception {
        appointment.setStatus(Status.COMPLETED); event.setNewStatus(Status.COMPLETED); appointment.setPerformedAt(null);
        assertEquals(fixture("preview-missing-date.json"), preview());
        assertNull(appointment.getPerformedAt());
    }
    @Test void inconsistentHistoryPreventsGeneration() throws Exception {
        event.setNewStatus(Status.CANCELED);
        var response = preview(); assertTrue(response.path("bundle").isNull());
        assertEquals("NOT_RUN", response.at("/validation/status").asText());
        assertTrue(response.path("issues").toString().contains("INCOMPLETE_HISTORY"));
    }
    @Test void missingRequesterConfigurationIsReportedAsDataIssue() throws Exception {
        properties.setRequesterIdentifier(null);
        var response = preview(); assertTrue(response.path("bundle").isNull());
        assertEquals("NOT_RUN", response.at("/validation/status").asText());
        assertTrue(response.path("issues").toString().contains("rira.requester-identifier"));
    }
    @Test void realTerminologyRejectsUnknownCodeAndPreservesBundle() throws Exception {
        appointment.getServiceType().setSigtapCode("9999999999");
        var response = preview(); assertTrue(response.path("bundle").isObject());
        assertEquals("INVALID", response.at("/validation/status").asText(), response.toString());
        assertTrue(response.at("/validation/messages").toString().contains("9999999999"));
        assertTrue(response.path("issues").isEmpty());
    }
    @ParameterizedTest @ValueSource(strings = {"EMPLOYEE", "PATIENT", "API"})
    void forbiddenRolesNeverReachRepositories(String role) throws Exception {
        mvc.perform(get("/appointments/42/rira/preview").with(user("synthetic-user").roles(role)))
            .andExpect(status().isForbidden());
        verifyNoInteractions(appointments, histories);
    }
    @Test void missingAppointmentUsesRealServiceNotFoundPath() throws Exception {
        when(appointments.findRiraById(42L)).thenReturn(Optional.empty());
        mvc.perform(get("/appointments/42/rira/preview").with(user("synthetic-admin").roles("ADMIN")))
            .andExpect(status().isNotFound());
        verifyNoInteractions(histories);
    }
}
