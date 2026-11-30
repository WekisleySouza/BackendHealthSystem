package com.project.healthsystem.unit.service.rira;

import com.fasterxml.jackson.databind.*;
import com.project.healthsystem.model.*;
import com.project.healthsystem.service.rira.*;
import com.project.healthsystem.service.rira.dto.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RiraBundleGeneratorTest {
    final ObjectMapper json = new ObjectMapper();
    final RiraBundleGenerator generator = new RiraBundleGenerator(json, new RiraReadinessValidator(new RiraCodeMapper()));
    final LocalDateTime requested = LocalDateTime.of(2026, 10, 1, 10, 0);
    final LocalDateTime scheduled = requested.plusDays(2);
    final RiraGenerationContext context = new RiraGenerationContext("12345", UUID.fromString("c1256970-5464-403d-99f9-f1ef1d1f81ea"),
        Instant.parse("2026-11-13T18:00:00Z"), ZoneId.of("America/Sao_Paulo"));
    Status status = Status.SCHEDULED;
    String author = "0000001", reason = "CID-10", reasonCode = "J350", procedure = "0404010032";
    LocalDateTime start = scheduled, end = scheduled.plusHours(1), performed = scheduled;
    LocalDateTime requestDate = requested;
    List<RiraBundleData.StatusEvent> history;

    RiraBundleData data() {
        return new RiraBundleData(42, status, Priority.PRIORITY, RequestCharacter.ELECTIVE, CareModality.AMBULATORY,
            "12345678901", procedure, "0000002", "0000003", author, "0000004", "225275", reason, reasonCode,
            requestDate, start, end, performed, history == null ? List.of(new RiraBundleData.StatusEvent(null, status, requested, "0000007")) : history);
    }
    RiraGenerationResult generate() { return generator.generate(data(), context); }
    JsonNode resource(JsonNode bundle, String type) {
        for (var entry : bundle.path("entry")) if (entry.path("resource").path("resourceType").asText().equals(type)) return entry.path("resource");
        fail("Missing " + type); return null;
    }
    void assertIssue(RiraGenerationResult result, String field) {
        assertNull(result.bundle()); assertTrue(result.issues().stream().anyMatch(i -> i.field().equals(field)), result.issues().toString());
    }
    @Test void generatesDocumentAndResolvesAllReferences() throws Exception {
        var result = generate(); assertTrue(result.issues().isEmpty(), result.issues().toString());
        var bundle = json.readTree(json.writeValueAsString(result.bundle()));
        assertEquals("document", bundle.path("type").asText());
        assertEquals("Composition", bundle.at("/entry/0/resource/resourceType").asText());
        assertEquals(4, bundle.path("entry").size());
        Set<String> urls = new HashSet<>();
        for (var entry : bundle.path("entry")) { assertTrue(urls.add(entry.path("fullUrl").asText())); UUID.fromString(entry.path("fullUrl").asText().substring(9)); }
        for (var reference : bundle.findValues("reference")) assertTrue(urls.contains(reference.asText()));
        var composition = resource(bundle, "Composition");
        assertEquals("2026-11-13", composition.path("date").asText());
        assertEquals("0000001", composition.at("/author/0/identifier/value").asText());
        assertEquals("booked", composition.at("/event/0/code/0/coding/0/code").asText());
        assertFalse(composition.at("/event/0").has("detail"));
        var appointment = resource(bundle, "Appointment");
        assertEquals("2026-10-03T10:00:00-03:00", appointment.path("start").asText());
        assertEquals("0000003", appointment.at("/supportingInformation/0/identifier/value").asText());
        assertFalse(appointment.has("created"));
        var request = resource(bundle, "ServiceRequest");
        assertEquals("proposal", request.path("intent").asText());
        assertEquals("routine", request.path("priority").asText());
        assertEquals(procedure, request.at("/code/coding/0/code").asText());
        assertEquals("0000002", request.at("/requester/identifier/value").asText());
        assertEquals("0000004", request.at("/performer/0/identifier/value").asText());
        assertFalse(request.has("occurrenceDateTime"));
        assertEquals(bundle, generate().bundle());
    }
    @ParameterizedTest @EnumSource(value = Status.class, names = {"PENDING_SCHEDULING", "PRE_SCHEDULED"})
    void pendingOmitsExecutionAndSchedulingEvenIfStored(Status input) {
        status = input; var result = generate(); assertNotNull(result.bundle());
        var appointment = resource(result.bundle(), "Appointment"); var request = resource(result.bundle(), "ServiceRequest");
        assertFalse(appointment.has("start")); assertFalse(appointment.has("end"));
        assertFalse(request.has("performer")); assertFalse(request.has("occurrenceDateTime"));
    }
    @ParameterizedTest
    @EnumSource(value = Status.class, names = {"PENDING_SCHEDULING", "PRE_SCHEDULED"})
    void pendingDetailUsesInstitutionAtEntry(Status input) {
        status = input;
        history = List.of(
            new RiraBundleData.StatusEvent(Status.PENDING_SCHEDULING, input, scheduled, "0000008"),
            new RiraBundleData.StatusEvent(null, Status.PENDING_SCHEDULING, requested, "0000007"));
        var event = resource(generate().bundle(), "Composition").at("/event/0");
        assertEquals(1, event.path("detail").size());
        assertEquals("0000007", event.at("/detail/0/identifier/value").asText());
        assertEquals("http://www.saude.gov.br/fhir/r4/StructureDefinition/BREstabelecimentoSaude-1.0",
            event.at("/detail/0/identifier/system").asText());
        assertEquals("2026-10-01T10:00:00-03:00", event.at("/period/end").asText());
    }

    @Test void pendingWithoutCnesOnEntryReportsHistoryIssue() {
        status = Status.PRE_SCHEDULED;
        history = List.of(
            new RiraBundleData.StatusEvent(Status.PENDING_SCHEDULING, status, scheduled, "0000008"),
            new RiraBundleData.StatusEvent(null, Status.PENDING_SCHEDULING, requested, null));
        assertIssue(generate(), "history.statusChangeCnes");
    }
    @Test void completedUsesActualExecutionDate() {
        status = Status.COMPLETED; performed = scheduled.plusHours(2);
        assertEquals("2026-10-03T12:00:00-03:00", resource(generate().bundle(), "ServiceRequest").path("occurrenceDateTime").asText());
        performed = null; assertIssue(generate(), "performedAt");
    }
    @ParameterizedTest @EnumSource(value = Status.class, names = {"NO_SHOW", "EXCUSED_ABSENSE", "UNJUSTIFIED_ABSENSE"})
    void absenceUsesInformedDateAndReportsMissingDate(Status input) {
        status = input;
        var result = generate(); assertNotNull(result.bundle(), result.issues().toString());
        assertEquals("2026-10-03T10:00:00-03:00", resource(result.bundle(), "ServiceRequest").path("occurrenceDateTime").asText());
        assertEquals("noshow", resource(result.bundle(), "Appointment").path("status").asText());
        performed = null; assertIssue(generate(), "performedAt");
    }
    @ParameterizedTest @EnumSource(value = Status.class, names = {"CANCELED", "RETURNED_TO_PATIENT"})
    void cancelledAndReturnedCanHaveNoScheduling(Status input) {
        status = input; start = null; end = null;
        var result = generate(); assertNotNull(result.bundle(), result.issues().toString());
        assertFalse(resource(result.bundle(), "Appointment").has("start"));
    }
    @Test void preservesDateAcrossEquivalentStatusTransitions() {
        status = Status.OVERDUE;
        history = List.of(new RiraBundleData.StatusEvent(Status.SCHEDULED, Status.OVERDUE, scheduled.plusDays(1), null),
            new RiraBundleData.StatusEvent(Status.PENDING_SCHEDULING, Status.SCHEDULED, requested, null));
        assertEquals("2026-10-01T10:00:00-03:00", resource(generate().bundle(), "Composition").at("/event/0/period/end").asText());
    }
    @Test void usesLatestReentryRatherThanFirstOccurrenceOfStatus() {
        history = List.of(new RiraBundleData.StatusEvent(Status.CANCELED, Status.SCHEDULED, scheduled, null),
            new RiraBundleData.StatusEvent(Status.SCHEDULED, Status.CANCELED, requested.plusHours(2), null),
            new RiraBundleData.StatusEvent(null, Status.SCHEDULED, requested, null));
        assertEquals("2026-10-03T10:00:00-03:00", resource(generate().bundle(), "Composition").at("/event/0/period/end").asText());
    }
    @Test void missingBrokenOrMismatchedHistoryDoesNotInventDate() {
        history = List.of(); assertIssue(generate(), "history");
        history = List.of(new RiraBundleData.StatusEvent(null, Status.COMPLETED, requested, null)); assertIssue(generate(), "history");
        status = Status.OVERDUE;
        history = List.of(new RiraBundleData.StatusEvent(Status.SCHEDULED, Status.OVERDUE, requested, null)); assertIssue(generate(), "history");
    }
    @Test void missingAuthorAndInvalidProcedureAreReportedTogether() {
        author = null; procedure = "123"; var result = generate();
        assertIssue(result, "authorInstituition.cnes"); assertIssue(result, "serviceType.sigtapCode");
    }
    @Test void rejectsInvalidPeriodsAndFutureExecution() {
        end = start.minusMinutes(1); assertIssue(generate(), "scheduledEndAt");
        end = null; assertIssue(generate(), "scheduledEndAt");
        end = start.plusHours(1); status = Status.COMPLETED; performed = LocalDateTime.of(2030, 1, 1, 1, 0); assertIssue(generate(), "performedAt");
    }
    @Test void requiresReasonForModernRequestAndSupportsCiap() {
        reason = null; reasonCode = null; assertIssue(generate(), "clinicalReason");
        reason = "CIAP-2"; reasonCode = "R90";
        assertEquals("http://www.saude.gov.br/fhir/r4/CodeSystem/BRCIAP2", resource(generate().bundle(), "Condition").at("/code/coding/0/system").asText());
        reason = "unknown"; assertIssue(generate(), "clinicalReason");
    }
    @Test void olderRequestCanOmitReasonWithoutDanglingReferences() {
        requestDate = LocalDateTime.of(2024, 1, 1, 1, 0); reason = null; reasonCode = null;
        var bundle = generate().bundle(); assertEquals(3, bundle.path("entry").size());
        assertFalse(resource(bundle, "ServiceRequest").has("reasonReference"));
    }
    @Test void missingConfigurationDoesNotGenerateFakeNamespace() {
        var invalid = new RiraGenerationContext(null, context.documentId(), context.generatedAt(), context.zoneId());
        assertIssue(generator.generate(data(), invalid), "rira.requester-identifier");
    }
    @Test void rejectsDstGapRatherThanSilentlyChangingTime() {
        requestDate = LocalDateTime.of(2018, 11, 4, 0, 30); assertIssue(generate(), "requestedAt");
    }
}
