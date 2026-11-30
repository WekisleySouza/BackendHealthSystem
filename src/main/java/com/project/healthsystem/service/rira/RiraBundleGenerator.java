package com.project.healthsystem.service.rira;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.*;
import com.project.healthsystem.service.rira.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Component
@RequiredArgsConstructor
public class RiraBundleGenerator {
    private static final String BASE = "http://www.saude.gov.br/fhir/r4/";
    private static final String INDIVIDUAL = BASE + "StructureDefinition/BRIndividuo-1.0";
    private static final String ESTABLISHMENT = BASE + "StructureDefinition/BREstabelecimentoSaude-1.0";
    private static final String SIGTAP = BASE + "CodeSystem/BRTabelaSUS";
    private static final String CBO = BASE + "CodeSystem/BRCBO";
    private final ObjectMapper json;
    private final RiraReadinessValidator readiness;

    public RiraGenerationResult generate(RiraBundleData d, RiraGenerationContext context) {
        var check = readiness.validate(d, context);
        if (!check.issues().isEmpty()) return new RiraGenerationResult(d.appointmentId(), null, check.issues());
        var status = check.status();
        var priority = check.priority();
        var modality = check.modality();
        var entryEvent = check.entryEvent();
        var reasonSystem = check.reasonSystem();
        boolean reasonPresent = check.reasonPresent();
        String regulation = status.regulationStatus().code();
        boolean pending = regulation.equals("pending");

        var bundle = json.createObjectNode().put("resourceType", "Bundle").put("type", "document");
        bundle.set("identifier", identifier(BASE + "NamingSystem/BRRNDS-" + context.requesterIdentifier(), context.documentId().toString()));
        bundle.put("timestamp", DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(context.generatedAt().atZone(context.zoneId())));
        var entries = bundle.putArray("entry");
        var composition = resource("Composition", "BRRegulacaoAssistencial");
        var appointment = resource("Appointment", "BRAgendamentoRegulacaoAssistencial");
        var request = resource("ServiceRequest", "BRRequisicaoRegulacaoAssistencial");
        String appointmentRef = referenceId(context, "appointment"), requestRef = referenceId(context, "request");
        String conditionRef = referenceId(context, "condition");
        add(entries, referenceId(context, "composition"), composition);
        add(entries, appointmentRef, appointment);
        add(entries, requestRef, request);
        composition.put("status", "final");
        composition.set("type", concept(BASE + "CodeSystem/BRTipoDocumento", "RA"));
        composition.putArray("category").add(concept(modality));
        composition.set("subject", logicalReference(INDIVIDUAL, d.patientIdentifier()));
        composition.put("date", context.generatedAt().atZone(context.zoneId()).toLocalDate().toString());
        composition.putArray("author").add(logicalReference(ESTABLISHMENT, d.authorCnes()));
        composition.put("title", "Regulação Assistencial");
        var event = composition.putArray("event").addObject();
        event.putArray("code").add(concept(status.regulationStatus()));
        event.putObject("period").put("end", date(entryEvent.occurredAt(), context));
        if (pending) {
            event.putArray("detail").add(logicalReference(ESTABLISHMENT, entryEvent.statusChangeCnes()));
        }
        composition.putArray("section").addObject().putArray("entry").add(reference(appointmentRef));
        appointment.put("status", status.appointmentStatus());
        appointment.putArray("serviceCategory").add(concept(modality));
        appointment.putArray("serviceType").add(concept(SIGTAP, d.procedureCode()));
        appointment.set("appointmentType", concept(priority));
        appointment.putArray("basedOn").add(reference(requestRef));
        var participant = appointment.putArray("participant").addObject();
        participant.putArray("type").add(concept(BASE + "CodeSystem/BRTipoParticipante", "PCT"));
        participant.set("actor", logicalReference(INDIVIDUAL, d.patientIdentifier()));
        participant.put("status", "accepted");
        if (present(d.regulatingCnes())) appointment.putArray("supportingInformation").add(logicalReference(ESTABLISHMENT, d.regulatingCnes()));
        request.put("status", status.serviceRequestStatus()).put("intent", "proposal");
        request.putArray("category").add(concept(modality));
        request.put("priority", priority.code());
        request.set("code", concept(SIGTAP, d.procedureCode()));
        request.set("subject", logicalReference(INDIVIDUAL, d.patientIdentifier()));
        request.put("authoredOn", date(d.requestedAt(), context));
        request.set("requester", logicalReference(ESTABLISHMENT, d.requestingCnes()));
        if (present(d.executingCbo())) {
            appointment.putArray("specialty").add(concept(CBO, d.executingCbo()));
            request.set("performerType", concept(CBO, d.executingCbo()));
        }
        if (!pending) {
            if (d.scheduledAt() != null) {
                appointment.put("start", date(d.scheduledAt(), context));
                appointment.put("end", date(d.scheduledEndAt(), context));
            }
            if (present(d.executingCnes())) request.putArray("performer").add(logicalReference(ESTABLISHMENT, d.executingCnes()));
            if (Set.of("attended", "absence").contains(regulation)) request.put("occurrenceDateTime", date(d.performedAt(), context));
        }
        if (reasonPresent) {
            var condition = resource("Condition", "BRProblemaDiagnostico");
            condition.set("code", concept(reasonSystem, d.clinicalReasonCode()));
            condition.set("subject", logicalReference(INDIVIDUAL, d.patientIdentifier()));
            add(entries, conditionRef, condition);
            appointment.putArray("reasonReference").add(reference(conditionRef));
            request.putArray("reasonReference").add(reference(conditionRef));
        }
        return new RiraGenerationResult(d.appointmentId(), bundle, List.of());
    }

    private boolean present(String value) { return value != null && !value.isBlank(); }
    private String date(LocalDateTime value, RiraGenerationContext c) { return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(value.atZone(c.zoneId())); }
    private ObjectNode identifier(String system, String value) { return json.createObjectNode().put("system", system).put("value", value); }
    private ObjectNode logicalReference(String system, String value) { return json.createObjectNode().set("identifier", identifier(system, value)); }
    private ObjectNode reference(String value) { return json.createObjectNode().put("reference", value); }
    private ObjectNode concept(RiraCodeMapper.Coding coding) { return concept(coding.system(), coding.code()); }
    private ObjectNode concept(String system, String code) {
        var result = json.createObjectNode(); result.putArray("coding").addObject().put("system", system).put("code", code); return result;
    }
    private ObjectNode resource(String type, String profile) {
        var result = json.createObjectNode().put("resourceType", type);
        result.putObject("meta").putArray("profile").add(BASE + "StructureDefinition/" + profile); return result;
    }
    private String referenceId(RiraGenerationContext c, String resource) {
        return "urn:uuid:" + UUID.nameUUIDFromBytes((c.documentId() + ":" + resource).getBytes(StandardCharsets.UTF_8));
    }
    private void add(ArrayNode entries, String url, ObjectNode resource) { entries.addObject().put("fullUrl", url).set("resource", resource); }
}
