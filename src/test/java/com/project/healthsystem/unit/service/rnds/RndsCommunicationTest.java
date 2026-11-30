package com.project.healthsystem.unit.service.rnds;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.healthsystem.config.RndsProperties;
import com.project.healthsystem.service.rira.RiraBundleValidator;
import com.project.healthsystem.service.rira.dto.RiraValidationResult;
import com.project.healthsystem.service.rnds.*;
import com.project.healthsystem.service.rnds.dto.RndsResponse;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import java.net.*;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RndsCommunicationTest {
    HttpServer server;
    ExecutorService serverThreads;
    RndsProperties properties;
    final ObjectMapper mapper = new ObjectMapper();
    final RiraBundleValidator validator = mock(RiraBundleValidator.class);
    final AtomicInteger authCalls = new AtomicInteger(), bundleCalls = new AtomicInteger();
    final AtomicReference<String> authBody = new AtomicReference<>("{\"access_token\":\"secret-token-1\",\"expires_in\":1800000}");
    final AtomicReference<String> bundleBody = new AtomicReference<>("");
    final AtomicInteger authStatus = new AtomicInteger(200), bundleStatus = new AtomicInteger(201);
    final AtomicLong delay = new AtomicLong();
    final AtomicReference<String> sentBody = new AtomicReference<>(), tokenHeader = new AtomicReference<>(), professionalHeader = new AtomicReference<>();
    MutableClock clock = new MutableClock();
    RndsTokenService tokens;
    RndsClient client;

    @BeforeEach void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serverThreads = Executors.newCachedThreadPool();
        server.setExecutor(serverThreads);
        server.createContext("/token", exchange -> {
            authCalls.incrementAndGet();
            assertEquals("GET", exchange.getRequestMethod());
            byte[] data = authBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(authStatus.get(), data.length);
            try (var out = exchange.getResponseBody()) { out.write(data); }
        });
        server.createContext("/Bundle", exchange -> {
            bundleCalls.incrementAndGet();
            assertEquals("POST", exchange.getRequestMethod());
            sentBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            tokenHeader.set(exchange.getRequestHeaders().getFirst(properties.getTokenHeader()));
            professionalHeader.set(exchange.getRequestHeaders().getFirst(properties.getProfessionalHeader()));
            assertEquals("application/fhir+json", exchange.getRequestHeaders().getFirst("Content-Type"));
            assertEquals("application/fhir+json", exchange.getRequestHeaders().getFirst("Accept"));
            try { Thread.sleep(delay.get()); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            exchange.getResponseHeaders().set("Location", "/Bundle/document-123");
            exchange.getResponseHeaders().set("X-Trace-Id", "trace-123");
            byte[] data = bundleBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(bundleStatus.get(), data.length == 0 ? -1 : data.length);
            try (var out = exchange.getResponseBody()) { if (data.length > 0) out.write(data); }
        });
        server.start();
        properties = new RndsProperties();
        properties.setEnabled(true);
        properties.setHeadersConfirmed(true);
        // Local transport tests inject a client directly. Production configuration rejects HTTP.
        properties.setAuthUrl(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/token"));
        properties.setBundleUrl(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/Bundle"));
        properties.setRequestTimeout(Duration.ofSeconds(3));
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        tokens = new RndsTokenService(properties, http, mapper, clock);
        client = new RndsClient(properties, http, tokens, mapper, validator);
        when(validator.validate(any())).thenReturn(new RiraValidationResult(RiraValidationResult.Status.VALID, "test", List.of()));
    }

    @AfterEach void stop() { server.stop(0); serverThreads.shutdownNow(); }
    com.fasterxml.jackson.databind.JsonNode bundle() { return mapper.createObjectNode().put("resourceType", "Bundle").put("id", "unchanged"); }

    @Test void reusesTokenUntilMarginInMilliseconds() {
        assertEquals("secret-token-1", tokens.getToken());
        clock.advance(Duration.ofMinutes(28));
        tokens.getToken();
        assertEquals(1, authCalls.get());
        clock.advance(Duration.ofMinutes(1));
        authBody.set("{\"access_token\":\"secret-token-2\",\"expires_in\":1800000}");
        assertEquals("secret-token-2", tokens.getToken());
        assertEquals(2, authCalls.get());
    }

    @Test void concurrentCallsShareOneRefresh() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<String>> jobs = new ArrayList<>();
            for (int i = 0; i < 16; i++) jobs.add(tokens::getToken);
            for (var future : pool.invokeAll(jobs)) assertEquals("secret-token-1", future.get());
            assertEquals(1, authCalls.get());
        } finally { pool.shutdownNow(); }
    }

    @Test void staleInvalidationDoesNotRemoveNewToken() {
        tokens.getToken();
        tokens.invalidate("secret-token-1");
        authBody.set("{\"access_token\":\"secret-token-2\",\"expires_in\":1800000}");
        tokens.getToken();
        tokens.invalidate("secret-token-1");
        assertEquals("secret-token-2", tokens.getToken());
        assertEquals(2, authCalls.get());
    }

    @Test void shortLifetimeUsesSmallerMargin() {
        authBody.set("{\"access_token\":\"short\",\"expires_in\":10000}");
        tokens.getToken();
        clock.advance(Duration.ofSeconds(4)); tokens.getToken();
        assertEquals(1, authCalls.get());
        clock.advance(Duration.ofSeconds(1)); tokens.getToken();
        assertEquals(2, authCalls.get());
    }

    @Test void rejectsMissingInvalidOrExpiredTokenResponseWithoutLeakingBody() {
        for (String body : List.of("null", "{}", "<html>secret-password</html>",
            "{\"access_token\":\"secret\",\"expires_in\":0}",
            "{\"access_token\":\"secret\",\"expires_in\":\"1800000\"}",
            "{\"access_token\":\"secret\\r\\nheader\",\"expires_in\":1800000}")) {
            authBody.set(body);
            var ex = assertThrows(RndsCommunicationException.class, tokens::getToken);
            assertEquals(RndsCommunicationException.Kind.INVALID_TOKEN_RESPONSE, ex.getKind());
            assertFalse(ex.getMessage().contains("secret"));
            assertNull(ex.getCause());
        }
    }

    @Test void authenticationDeniedDoesNotSendBundle() {
        authStatus.set(403);
        var ex = assertThrows(RndsCommunicationException.class, () -> client.sendBundle(bundle(), "12345678901"));
        assertEquals(RndsCommunicationException.Kind.AUTHENTICATION, ex.getKind());
        assertEquals(0, bundleCalls.get());
    }

    @Test void sendsHeadersAndSameDocumentAndDoesNotClaimFinalAcceptance() throws Exception {
        var document = bundle();
        var result = client.sendBundle(document, "12345678901");
        assertEquals(document, mapper.readTree(sentBody.get()));
        assertEquals("Bearer secret-token-1", tokenHeader.get());
        assertEquals("12345678901", professionalHeader.get());
        assertEquals(RndsResponse.Status.HTTP_RECEIVED, result.status());
        assertEquals("/Bundle/document-123", result.location());
        assertEquals("trace-123", result.requestId());
        assertEquals(1, bundleCalls.get());
        verify(validator).validate(document);
    }

    @Test void supportsConfirmedCustomHeadersAndCns() {
        properties.setTokenHeader("X-Rnds-Token");
        properties.setProfessionalHeader("X-Professional");
        properties.setProfessionalIdentifier(RndsProperties.ProfessionalIdentifier.CNS);
        client.sendBundle(bundle(), "123456789012345");
        assertEquals("123456789012345", professionalHeader.get());
        assertEquals("Bearer secret-token-1", tokenHeader.get());
    }

    @Test void disabledOrUnconfirmedNeverContactsNetwork() {
        properties.setEnabled(false);
        assertEquals(RndsCommunicationException.Kind.DISABLED,
            assertThrows(RndsCommunicationException.class, tokens::getToken).getKind());
        assertThrows(RndsCommunicationException.class, () -> client.sendBundle(bundle(), "12345678901"));
        properties.setEnabled(true); properties.setHeadersConfirmed(false);
        assertEquals(RndsCommunicationException.Kind.CONFIGURATION,
            assertThrows(RndsCommunicationException.class, () -> client.sendBundle(bundle(), "12345678901")).getKind());
        assertEquals(0, authCalls.get()); assertEquals(0, bundleCalls.get());
    }

    @Test void invalidProfessionalStopsBeforeToken() {
        properties.setProfessionalIdentifier(RndsProperties.ProfessionalIdentifier.CPF);
        for (String value : List.of("", "123", "123456789012345", "12345678901\r\nX:bad"))
            assertEquals(RndsCommunicationException.Kind.INVALID_PROFESSIONAL,
                assertThrows(RndsCommunicationException.class, () -> client.sendBundle(bundle(), value)).getKind());
        assertEquals(0, authCalls.get());
    }

    @Test void invalidAndIncompleteBundlesAreNotSent() {
        for (var status : List.of(RiraValidationResult.Status.INVALID, RiraValidationResult.Status.INCOMPLETE,
                RiraValidationResult.Status.NOT_RUN)) {
            when(validator.validate(any())).thenReturn(new RiraValidationResult(status, "test", List.of()));
            assertEquals(RndsCommunicationException.Kind.INVALID_BUNDLE,
                assertThrows(RndsCommunicationException.class, () -> client.sendBundle(bundle(), "12345678901")).getKind());
        }
        assertThrows(RndsCommunicationException.class, () -> client.sendBundle(null, "12345678901"));
        assertEquals(0, authCalls.get()); assertEquals(0, bundleCalls.get());
    }

    @Test void parsesOperationOutcomeAndRedactsToken() {
        bundleStatus.set(422);
        bundleBody.set("""
            {"resourceType":"OperationOutcome","issue":[{"severity":"error","code":"invalid",
            "details":{"text":"Dado inválido"},"diagnostics":"secret-token-1 não deve aparecer",
            "expression":["Bundle.entry[0]"]}]}
            """);
        var result = client.sendBundle(bundle(), "12345678901");
        assertEquals(RndsResponse.Status.REJECTED, result.status());
        assertEquals("invalid", result.issues().get(0).code());
        assertEquals("Dado inválido", result.issues().get(0).details());
        assertEquals(List.of("Bundle.entry[0]"), result.issues().get(0).expression());
        assertFalse(result.toString().contains("secret-token-1"));
    }

    @Test void outcomeErrorOverridesSuccessfulHttpStatus() {
        bundleBody.set("{\"resourceType\":\"OperationOutcome\",\"issue\":[{\"severity\":\"fatal\",\"code\":\"exception\"}]}");
        assertEquals(RndsResponse.Status.REJECTED, client.sendBundle(bundle(), "12345678901").status());
    }

    @Test void acceptedForProcessingIsNotFinalAcceptance() {
        bundleStatus.set(202);
        assertEquals(RndsResponse.Status.ACCEPTED_FOR_PROCESSING, client.sendBundle(bundle(), "12345678901").status());
    }

    @Test void classifiesHtmlForbiddenTextNotFoundAndServerFailure() {
        int[] codes = {403, 404, 500, 429, 302, 200};
        var statuses = List.of(RndsResponse.Status.FORBIDDEN, RndsResponse.Status.REJECTED,
            RndsResponse.Status.UNKNOWN, RndsResponse.Status.UNAVAILABLE,
            RndsResponse.Status.UNEXPECTED_RESPONSE, RndsResponse.Status.UNEXPECTED_RESPONSE);
        bundleBody.set("<html>Forbidden</html>");
        for (int i = 0; i < codes.length; i++) {
            bundleStatus.set(codes[i]);
            assertEquals(statuses.get(i), client.sendBundle(bundle(), "12345678901").status());
        }
        assertEquals(codes.length, bundleCalls.get()); // No redirects or automatic resubmissions.
    }

    @Test void unauthorizedInvalidatesTokenButDoesNotRepeatPost() {
        bundleStatus.set(401);
        assertEquals(RndsResponse.Status.AUTHENTICATION_FAILED, client.sendBundle(bundle(), "12345678901").status());
        assertEquals(1, bundleCalls.get()); assertEquals(1, authCalls.get());
        tokens.getToken();
        assertEquals(2, authCalls.get());
    }

    @Test void timeoutIsUnknownAndPostIsNotRepeated() {
        properties.setRequestTimeout(Duration.ofMillis(250));
        tokens.getToken();
        delay.set(1200);
        var ex = assertThrows(RndsCommunicationException.class, () -> client.sendBundle(bundle(), "12345678901"));
        assertEquals(RndsCommunicationException.Kind.RESULT_UNKNOWN, ex.getKind());
        assertEquals(1, bundleCalls.get());
        assertNull(ex.getCause());
    }

    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-18T12:00:00Z");
        void advance(Duration duration) { now = now.plus(duration); }
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }
}
