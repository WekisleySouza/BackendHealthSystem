package com.project.healthsystem.unit.service.rira;

import com.project.healthsystem.config.RiraProperties;
import com.project.healthsystem.exceptions.NotFoundException;
import com.project.healthsystem.model.*;
import com.project.healthsystem.repository.*;
import com.project.healthsystem.service.rira.*;
import com.project.healthsystem.service.rira.dto.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RiraBundleServiceTest {
    final AppointmentRepository appointments = mock(AppointmentRepository.class);
    final AppointmentStatusHistoryRepository histories = mock(AppointmentStatusHistoryRepository.class);
    final RiraBundleGenerator generator = mock(RiraBundleGenerator.class);
    final RiraBundleValidator validator = mock(RiraBundleValidator.class);
    final RiraProperties properties = new RiraProperties();
    final RiraBundleService service = new RiraBundleService(appointments, histories, generator, properties, validator);

    @Test void readsExplicitInstitutionsAndHistoryWithoutWritesOrLegacyFallback() {
        var a = new Appointment(); a.setId(42L); a.setStatus(Status.SCHEDULED);
        var legacy = new Instituition(); legacy.setCnes("9999999"); a.setInstituition(legacy);
        var requester = new Instituition(); requester.setCnes("0000001"); a.setRequestingInstituition(requester);
        var patient = new Patient(); var person = new Person(); person.setCpf("12345678901"); patient.setPerson(person); a.setPatient(patient);
        var event = new AppointmentStatusHistory(); event.setNewStatus(Status.SCHEDULED); event.setOccurredAt(LocalDateTime.of(2026, 1, 1, 10, 0));
        when(appointments.findRiraById(42L)).thenReturn(Optional.of(a));
        when(histories.findByAppointmentIdOrderByRecordedAtDescIdDesc(42L)).thenReturn(List.of(event));
        when(generator.generate(any(), any())).thenReturn(new RiraGenerationResult(42L, null, List.of()));
        service.generatePreview(42L);
        verifyNoInteractions(validator);
        var data = ArgumentCaptor.forClass(RiraBundleData.class); var context = ArgumentCaptor.forClass(RiraGenerationContext.class);
        verify(generator).generate(data.capture(), context.capture());
        assertEquals("0000001", data.getValue().requestingCnes()); assertNull(data.getValue().executingCnes());
        assertNull(data.getValue().authorCnes()); assertEquals("12345678901", data.getValue().patientIdentifier());
        assertEquals(event.getOccurredAt(), data.getValue().history().get(0).occurredAt());
        assertNotNull(context.getValue().documentId()); assertEquals("America/Sao_Paulo", context.getValue().zoneId().getId());
        verify(appointments).findRiraById(42L); verify(histories).findByAppointmentIdOrderByRecordedAtDescIdDesc(42L);
        verifyNoMoreInteractions(appointments, histories);
    }
    @Test void validatesGeneratedBundleAndPreservesResult() {
        var a = new Appointment(); a.setId(42L);
        when(appointments.findRiraById(42L)).thenReturn(Optional.of(a));
        when(histories.findByAppointmentIdOrderByRecordedAtDescIdDesc(42L)).thenReturn(List.of());
        var bundle = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode().put("resourceType", "Bundle");
        when(generator.generate(any(), any())).thenReturn(new RiraGenerationResult(42L, bundle, List.of()));
        var validation = new RiraValidationResult(RiraValidationResult.Status.INVALID,
            RiraValidationResult.PROFILE_VERSION, List.of());
        when(validator.validate(bundle)).thenReturn(validation);
        var result = service.generatePreview(42L);
        assertSame(bundle, result.bundle()); assertSame(validation, result.validation());
        verify(validator).validate(bundle);
    }
    @Test void missingAppointmentUsesExistingNotFoundException() {
        when(appointments.findRiraById(42L)).thenReturn(Optional.empty());
        assertThrows(NotFoundException.class, () -> service.generatePreview(42L)); verifyNoInteractions(generator, histories);
    }
    @Test void invalidZoneIsReportedWithoutGenerating() {
        when(appointments.findRiraById(42L)).thenReturn(Optional.of(new Appointment())); properties.setZoneId("invalid");
        var result = service.generatePreview(42L); assertNull(result.bundle()); assertEquals("rira.zone-id", result.issues().get(0).field());
        verifyNoInteractions(generator, histories);
    }
}
