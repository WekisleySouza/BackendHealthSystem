package com.project.healthsystem.service.rira;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.healthsystem.config.RiraValidationConfig;
import com.project.healthsystem.service.rira.dto.RiraValidationResult;
import com.project.healthsystem.service.rira.dto.RiraValidationResult.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import java.util.*;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

@Component
@RequiredArgsConstructor
public class RiraBundleValidator {
    private static final String PROFILE = "http://www.saude.gov.br/fhir/r4/StructureDefinition/";
    private static final Map<String, String> PROFILES = Map.of(
        "Composition", PROFILE + "BRRegulacaoAssistencial", "Appointment", PROFILE + "BRAgendamentoRegulacaoAssistencial",
        "ServiceRequest", PROFILE + "BRRequisicaoRegulacaoAssistencial", "Condition", PROFILE + "BRProblemaDiagnostico");
    private final ObjectProvider<RiraValidationConfig.Engine> engineProvider;

    // Serializes deep validation to limit concurrent memory/CPU use on the VPS.
    public synchronized RiraValidationResult validate(JsonNode bundle) {
        var messages = new ArrayList<Message>();
        if (bundle == null || !bundle.isObject() || !"Bundle".equals(bundle.path("resourceType").asText())) {
            add(messages, Severity.ERROR, "NOT_A_BUNDLE", "Bundle", "Informe um recurso Bundle.");
            return result(Status.INVALID, messages);
        }
        inspectDocument(bundle, messages);
        try {
            var engine = engineProvider.getObject();
            for (var entry : bundle.path("entry")) {
                var resource = entry.path("resource");
                for (var profile : resource.path("meta").path("profile")) {
                    if (engine.support().fetchStructureDefinition(profile.asText()) == null)
                        add(messages, Severity.ERROR, "PROFILE_UNAVAILABLE", "meta.profile", "Perfil não disponível localmente: " + profile.asText());
                }
            }
            // Check availability explicitly; a failed profile match alone cannot tell why validation failed.
            Set<String> missingSystems = new HashSet<>();
            for (var codingArray : bundle.findValues("coding")) {
                for (var coding : codingArray) {
                    String system = coding.path("system").asText();
                    String version = coding.path("version").asText();
                    String canonical = version.isBlank() ? system : system + "|" + version;
                    if (!system.isBlank() && engine.support().fetchCodeSystem(canonical) == null && missingSystems.add(canonical))
                        add(messages, Severity.ERROR, "TERMINOLOGY_UNAVAILABLE", "coding.system",
                            "Terminologia não disponível localmente: " + canonical);
                }
            }
            var outcome = engine.validator().validateWithResult(bundle.toString());
            for (var message : outcome.getMessages()) {
                var severity = switch (message.getSeverity()) {
                    case FATAL -> Severity.FATAL;
                    case ERROR -> Severity.ERROR;
                    case WARNING -> Severity.WARNING;
                    default -> Severity.INFORMATION;
                };
                add(messages, severity, "FHIR_VALIDATION", message.getLocationString(), message.getMessage());
            }
        } catch (Exception ex) {
            // Do not include exception payloads: parsers may echo personal or clinical data.
            add(messages, Severity.ERROR, "VALIDATOR_UNAVAILABLE", "validation", "Não foi possível concluir a validação local. Confira os pacotes e dependências do validador.");
            return result(Status.INCOMPLETE, messages);
        }
        boolean incomplete = messages.stream().anyMatch(m -> m.code().equals("PROFILE_UNAVAILABLE") || m.code().equals("TERMINOLOGY_UNAVAILABLE") ||
            (m.severity() == Severity.WARNING && !advisory(m.message())) || unavailable(m.message()));
        boolean errors = messages.stream().anyMatch(m -> m.severity() == Severity.ERROR || m.severity() == Severity.FATAL);
        return result(incomplete ? Status.INCOMPLETE : errors ? Status.INVALID : Status.VALID, messages);
    }

    private void inspectDocument(JsonNode bundle, List<Message> messages) {
        if (!"document".equals(bundle.path("type").asText()))
            add(messages, Severity.ERROR, "INVALID_DOCUMENT_TYPE", "Bundle.type", "O Bundle RIRA deve ser document.");
        if (!"Composition".equals(bundle.at("/entry/0/resource/resourceType").asText()))
            add(messages, Severity.ERROR, "COMPOSITION_FIRST", "Bundle.entry[0]", "Composition deve ser a primeira entrada.");
        Set<String> urls = new HashSet<>(); Map<String, Integer> counts = new HashMap<>();
        int index = 0;
        for (var entry : bundle.path("entry")) {
            String location = "Bundle.entry[" + index++ + "]";
            String url = entry.path("fullUrl").asText();
            try {
                if (!url.startsWith("urn:uuid:")) throw new IllegalArgumentException();
                UUID.fromString(url.substring(9));
            } catch (IllegalArgumentException ex) {
                add(messages, Severity.ERROR, "INVALID_FULL_URL", location + ".fullUrl", "Use uma URN UUID válida.");
            }
            if (!urls.add(url)) add(messages, Severity.ERROR, "DUPLICATE_FULL_URL", location, "fullUrl duplicada.");
            var resource = entry.path("resource"); String type = resource.path("resourceType").asText();
            counts.merge(type, 1, Integer::sum);
            if ("Appointment".equals(type) && resource.has("start") && resource.has("end")) {
                try {
                    if (OffsetDateTime.parse(resource.path("end").asText()).toInstant()
                        .isBefore(OffsetDateTime.parse(resource.path("start").asText()).toInstant()))
                        add(messages, Severity.ERROR, "INVALID_PERIOD", location + ".resource.end", "O fim não pode anteceder o início.");
                } catch (DateTimeParseException ex) {
                    add(messages, Severity.ERROR, "INVALID_DATE", location + ".resource", "Agendamento deve conter datas com fuso horário válido.");
                }
            }
            String required = PROFILES.get(type);
            if (required == null) add(messages, Severity.ERROR, "UNSUPPORTED_RESOURCE", location, "Recurso fora do documento RIRA suportado.");
            else {
                boolean found = false;
                for (var profile : resource.path("meta").path("profile"))
                    if (profile.asText().equals(required) || profile.asText().equals(required + "|1.0.0-release")) found = true;
                if (!found) add(messages, Severity.ERROR, "MISSING_PROFILE", location + ".resource.meta.profile", "Informe o perfil RIRA do recurso.");
            }
        }
        for (String type : List.of("Composition", "Appointment", "ServiceRequest"))
            if (counts.getOrDefault(type, 0) != 1) add(messages, Severity.ERROR, "RESOURCE_COUNT", "Bundle.entry", "Esperado exatamente um recurso " + type + ".");
        if (counts.getOrDefault("Condition", 0) > 1) add(messages, Severity.ERROR, "RESOURCE_COUNT", "Bundle.entry", "Esperado no máximo um motivo clínico.");
        for (var ref : bundle.findValues("reference"))
            if (!urls.contains(ref.asText())) add(messages, Severity.ERROR, "UNRESOLVED_REFERENCE", "Bundle.entry", "Referência interna não resolvida.");
    }

    // Keep recommendations visible without confusing them with a check that could not run.
    // Other warnings remain conservative: validation is incomplete until reviewed.
    private boolean advisory(String message) {
        if (message == null) return false;
        return message.contains("Constraint failed: dom-6:") ||
            (message.startsWith("None of the codings provided are in the value set") &&
             message.contains("unless it has no suitable code"));
    }

    private boolean unavailable(String message) {
        if (message == null) return false;
        String text = message.toLowerCase(Locale.ROOT);
        return text.contains("unable to resolve") || text.contains("unknown codesystem") || text.contains("unknown valueset") ||
            // A resource failing to match a loaded profile is invalid, not an unavailable profile.
            (text.contains("unable to find") && !text.startsWith("unable to find a profile match for ")) ||
            text.contains("could not be resolved") || text.contains("not been checked") ||
            text.contains("not supported") || text.contains("not available");
    }
    private void add(List<Message> messages, Severity severity, String code, String location, String message) {
        messages.add(new Message(severity, code, location, message));
    }
    private RiraValidationResult result(Status status, List<Message> messages) {
        return new RiraValidationResult(status, RiraValidationResult.PROFILE_VERSION, messages);
    }
}
