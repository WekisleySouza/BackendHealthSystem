package com.project.healthsystem.service.rnds;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.healthsystem.config.RndsProperties;
import com.project.healthsystem.service.rira.RiraBundleValidator;
import com.project.healthsystem.service.rnds.dto.RndsResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import static com.project.healthsystem.service.rnds.RndsCommunicationException.Kind.*;
import static com.project.healthsystem.service.rnds.dto.RndsResponse.Status.*;

@Service
@ConditionalOnProperty(prefix = "rnds", name = "enabled", havingValue = "true")
public class RndsClient {
    private final RndsProperties properties;
    private final HttpClient http;
    private final RndsTokenService tokens;
    private final ObjectMapper mapper;
    private final RiraBundleValidator validator;

    public RndsClient(RndsProperties properties, @Qualifier("rndsHttpClient") HttpClient http,
                      RndsTokenService tokens, ObjectMapper mapper, RiraBundleValidator validator) {
        this.properties = properties; this.http = http; this.tokens = tokens;
        this.mapper = mapper; this.validator = validator;
    }

    public RndsResponse sendBundle(JsonNode bundle, String professional) {
        if (!properties.isEnabled()) throw new RndsCommunicationException(DISABLED, "Integração RNDS desativada.");
        if (!properties.isHeadersConfirmed())
            throw new RndsCommunicationException(CONFIGURATION, "Confirme os headers de envio RNDS na configuração.");
        String pattern = switch (properties.getProfessionalIdentifier()) {
            case CPF -> "[0-9]{11}";
            case CNS -> "[0-9]{15}";
            case CPF_OR_CNS -> "([0-9]{11}|[0-9]{15})";
        };
        if (professional == null || !professional.matches(pattern))
            throw new RndsCommunicationException(INVALID_PROFESSIONAL, "Identificação do profissional inválida.");
        // Snapshot before validation prevents caller mutation between validation and serialization.
        JsonNode snapshot = bundle == null ? null : bundle.deepCopy();
        if (snapshot == null || !validator.validate(snapshot).valid())
            throw new RndsCommunicationException(INVALID_BUNDLE, "O Bundle precisa passar pela validação RIRA.");
        String token = tokens.getToken();
        HttpResponse<String> response;
        try {
            var request = HttpRequest.newBuilder(properties.getBundleUrl())
                .timeout(properties.getRequestTimeout())
                .header(properties.getTokenHeader(), "Bearer " + token)
                .header(properties.getProfessionalHeader(), professional)
                .header("Content-Type", "application/fhir+json")
                .header("Accept", "application/fhir+json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(snapshot))).build();
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new RndsCommunicationException(RESULT_UNKNOWN,
                "Envio interrompido. Confirme o recebimento na RNDS antes de repetir.");
        } catch (Exception ex) {
            throw new RndsCommunicationException(RESULT_UNKNOWN,
                "Não foi possível confirmar o resultado do envio. Não repita automaticamente.");
        }
        int code = response.statusCode();
        if (code == 401) tokens.invalidate(token);
        List<RndsResponse.Issue> issues = new ArrayList<>();
        boolean recognizedBody = response.body() == null || response.body().isBlank();
        try {
            JsonNode body = recognizedBody ? null : mapper.readTree(response.body());
            if (body != null && "OperationOutcome".equals(body.path("resourceType").asText())
                && body.path("issue").isArray() && !body.path("issue").isEmpty()) {
                recognizedBody = true;
                for (JsonNode issue : body.path("issue")) {
                    List<String> expression = new ArrayList<>();
                    for (JsonNode value : issue.path("expression")) expression.add(clean(value.asText(), token));
                    issues.add(new RndsResponse.Issue(clean(issue.path("severity").asText(), token),
                        clean(issue.path("code").asText(), token),
                        clean(issue.path("details").path("text").asText(), token),
                        clean(issue.path("diagnostics").asText(), token), expression));
                }
            } else if (body != null) recognizedBody = "Bundle".equals(body.path("resourceType").asText());
        } catch (Exception ignored) { recognizedBody = false; }
        boolean outcomeError = issues.stream().anyMatch(i -> "error".equals(i.severity()) || "fatal".equals(i.severity()));
        RndsResponse.Status status;
        if (code == 401) status = AUTHENTICATION_FAILED;
        else if (code == 403) status = FORBIDDEN;
        else if (code >= 500) status = UNKNOWN; // Server failure may occur after persistence.
        else if (code == 429) status = RndsResponse.Status.UNAVAILABLE;
        else if (code >= 400) status = REJECTED;
        else if (code >= 200 && code < 300) {
            if (outcomeError) status = REJECTED;
            else if (!recognizedBody) status = UNEXPECTED_RESPONSE;
            else status = code == 202 ? ACCEPTED_FOR_PROCESSING : HTTP_RECEIVED;
        } else status = UNEXPECTED_RESPONSE;
        return new RndsResponse(code, status,
            clean(response.headers().firstValue("Location").orElse(null), token),
            clean(response.headers().firstValue("X-Trace-Id").orElse(null), token), issues);
    }

    private String clean(String value, String token) {
        if (value == null) return null;
        String safe = value.replace(token, "[REDACTED]");
        return safe.length() > 4096 ? safe.substring(0, 4096) : safe;
    }
}
