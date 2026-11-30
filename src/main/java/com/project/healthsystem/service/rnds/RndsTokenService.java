package com.project.healthsystem.service.rnds;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.healthsystem.config.RndsProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import static com.project.healthsystem.service.rnds.RndsCommunicationException.Kind.*;

@Service
@ConditionalOnProperty(prefix = "rnds", name = "enabled", havingValue = "true")
public class RndsTokenService {
    private final RndsProperties properties;
    private final HttpClient http;
    private final ObjectMapper mapper;
    private final Clock clock;
    private String cachedToken;
    private Instant reuseUntil = Instant.MIN;

    public RndsTokenService(RndsProperties properties, @Qualifier("rndsHttpClient") HttpClient http,
                            ObjectMapper mapper, @Qualifier("rndsClock") Clock clock) {
        this.properties = properties; this.http = http; this.mapper = mapper; this.clock = clock;
    }

    public synchronized String getToken() {
        if (!properties.isEnabled()) throw new RndsCommunicationException(DISABLED, "Integração RNDS desativada.");
        if (cachedToken != null && clock.instant().isBefore(reuseUntil)) return cachedToken;
        cachedToken = null;
        Instant requestedAt = clock.instant();
        HttpResponse<String> response;
        try {
            var request = HttpRequest.newBuilder(properties.getAuthUrl())
                .timeout(properties.getRequestTimeout()).header("Accept", "application/json").GET().build();
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new RndsCommunicationException(UNAVAILABLE, "Autenticação RNDS interrompida.");
        } catch (Exception ex) {
            throw new RndsCommunicationException(UNAVAILABLE, "Não foi possível obter o token RNDS.");
        }
        if (response.statusCode() == 401 || response.statusCode() == 403)
            throw new RndsCommunicationException(AUTHENTICATION, "Autenticação RNDS recusada.");
        if (response.statusCode() != 200)
            throw new RndsCommunicationException(UNAVAILABLE, "Serviço de autenticação RNDS não retornou sucesso.");
        try {
            var body = mapper.readTree(response.body());
            var access = body.path("access_token");
            var expires = body.path("expires_in");
            if (!access.isTextual() || access.asText().isBlank()
                || !access.asText().matches("[\\x21-\\x7E]+")
                || !expires.isIntegralNumber() || !expires.canConvertToLong() || expires.longValue() <= 0)
                throw new IllegalArgumentException();
            // RNDS documentation defines expires_in in milliseconds, not OAuth seconds.
            Duration lifetime = Duration.ofMillis(expires.longValue());
            Duration margin = properties.getTokenRefreshMargin().compareTo(lifetime.dividedBy(2)) > 0
                ? lifetime.dividedBy(2) : properties.getTokenRefreshMargin();
            Instant deadline = requestedAt.plus(lifetime).minus(margin);
            if (!clock.instant().isBefore(deadline)) throw new IllegalArgumentException();
            cachedToken = access.asText();
            reuseUntil = deadline;
            return cachedToken;
        } catch (Exception ex) {
            throw new RndsCommunicationException(INVALID_TOKEN_RESPONSE,
                "Resposta RNDS sem token e prazo de validade utilizáveis.");
        }
    }

    /** Invalidate only the rejected token: another request may already have renewed it. */
    public synchronized void invalidate(String rejectedToken) {
        if (cachedToken != null && cachedToken.equals(rejectedToken)) {
            cachedToken = null;
            reuseUntil = Instant.MIN;
        }
    }
}
