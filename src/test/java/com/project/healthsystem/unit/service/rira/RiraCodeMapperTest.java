package com.project.healthsystem.unit.service.rira;

import com.project.healthsystem.exceptions.InvalidDataException;
import com.project.healthsystem.model.*;
import com.project.healthsystem.service.rira.RiraCodeMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.*;

class RiraCodeMapperTest {
    private final RiraCodeMapper mapper = new RiraCodeMapper();

    @ParameterizedTest
    @CsvSource({
        "PENDING_SCHEDULING,pending,proposed,active",
        "PRE_SCHEDULED,pending,proposed,active",
        "SCHEDULED,booked,booked,active",
        "OVERDUE,booked,booked,active",
        "COMPLETED,attended,fulfilled,completed",
        "CANCELED,cancelled,cancelled,revoked",
        "EXCUSED_ABSENSE,absence,noshow,completed",
        "UNJUSTIFIED_ABSENSE,absence,noshow,completed",
        "NO_SHOW,absence,noshow,completed",
        "RETURNED_TO_PATIENT,returned-to-requester,waitlist,on-hold"
    })
    void mapsAllStatusTriplets(Status status, String regulation, String appointment, String request) {
        var codes = mapper.mapStatus(status);
        assertEquals("http://www.saude.gov.br/fhir/r4/CodeSystem/BRStatusRegulacaoAssistencial", codes.regulationStatus().system());
        assertEquals(regulation, codes.regulationStatus().code());
        assertEquals(appointment, codes.appointmentStatus());
        assertEquals(request, codes.serviceRequestStatus());
    }

    @ParameterizedTest
    @CsvSource({"ELECTIVE,ELECTIVE,routine", "PRIORITY,ELECTIVE,routine", "URGENT,URGENT,urgent"})
    void acceptsCompatibleCharacterAndUsesPriorityWhenCharacterIsMissing(Priority priority, RequestCharacter character, String code) {
        var expected = new RiraCodeMapper.Coding("http://hl7.org/fhir/request-priority", code);
        assertEquals(expected, mapper.mapPriority(priority, character));
        assertEquals(expected, mapper.mapPriority(priority, null));
    }

    @ParameterizedTest
    @CsvSource({"ELECTIVE,URGENT", "PRIORITY,URGENT", "URGENT,ELECTIVE"})
    void rejectsConflictingCharacter(Priority priority, RequestCharacter character) {
        var error = assertThrows(InvalidDataException.class, () -> mapper.mapPriority(priority, character));
        assertTrue(error.getMessage().contains("incompatível"));
        assertTrue(error.getMessage().contains(priority.getLabel()));
    }

    @ParameterizedTest
    @CsvSource({"AMBULATORY,09", "HOSPITAL,04"})
    void preservesModalityLeadingZeros(CareModality modality, String code) {
        var result = mapper.mapCareModality(modality);
        assertEquals("http://www.saude.gov.br/fhir/r4/CodeSystem/BRModalidadeAssistencial", result.system());
        assertEquals(code, result.code());
        assertEquals(2, result.code().length());
    }

    @Test void rejectsMissingRequiredInputsWithoutGuessing() {
        assertThrows(InvalidDataException.class, () -> mapper.mapStatus(null));
        assertThrows(InvalidDataException.class, () -> mapper.mapCareModality(null));
        assertThrows(InvalidDataException.class, () -> mapper.mapPriority(null, null));
        for (var character : RequestCharacter.values())
            assertThrows(InvalidDataException.class, () -> mapper.mapPriority(null, character));
    }

    @ParameterizedTest
    @EnumSource(Status.class)
    void everyInternalStatusHasAnExplicitMapping(Status status) {
        assertNotNull(mapper.mapStatus(status));
    }

    @Test void doesNotChangeInternalLabelsOrCollapseInternalStatuses() {
        mapper.mapStatus(Status.NO_SHOW);
        mapper.mapStatus(Status.RETURNED_TO_PATIENT);
        mapper.mapPriority(Priority.PRIORITY, null);
        assertEquals("Paciente faltou", Status.NO_SHOW.getLabel());
        assertEquals("Devolvido para o paciente", Status.RETURNED_TO_PATIENT.getLabel());
        assertEquals("Prioritário", Priority.PRIORITY.getLabel());
        assertNotEquals(Status.NO_SHOW, Status.EXCUSED_ABSENSE);
    }
}
