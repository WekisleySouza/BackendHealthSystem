package com.project.healthsystem.unit.service.rnds;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.healthsystem.config.*;
import com.project.healthsystem.service.rira.RiraBundleValidator;
import com.project.healthsystem.service.rnds.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.*;
import java.security.KeyStore;
import java.time.Duration;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RndsConfigurationTest {
    @TempDir Path temp;
    RndsProperties properties() {
        var p = new RndsProperties();
        p.setAuthUrl(URI.create("https://auth.example.test/api/token"));
        p.setBundleUrl(URI.create("https://services.example.test/api/fhir/r4/Bundle"));
        p.setCertificateFile(temp.resolve("certificate.p12"));
        p.setPasswordFile(temp.resolve("password"));
        return p;
    }

    @Test void disabledContextDoesNotReadSecretsOrCreateClients() {
        new ApplicationContextRunner()
            .withUserConfiguration(RndsProperties.class, RndsHttpConfig.class, RndsTokenService.class, RndsClient.class)
            .run(context -> {
                assertNull(context.getStartupFailure());
                assertTrue(context.getBeansOfType(RndsClient.class).isEmpty());
                assertTrue(context.getBeansOfType(RndsTokenService.class).isEmpty());
                assertTrue(context.getBeansOfType(HttpClient.class).isEmpty());
            });
    }

    @Test void enabledContextRejectsMissingConfiguration() {
        new ApplicationContextRunner()
            .withUserConfiguration(RndsProperties.class, RndsHttpConfig.class)
            .withPropertyValues("rnds.enabled=true")
            .run(context -> assertNotNull(context.getStartupFailure()));
    }

    @Test void rejectsUnsafeUrlsHeaderCollisionsAndInvalidTimeouts() {
        var p = properties(); assertDoesNotThrow(p::validate);
        for (String value : new String[]{"http://auth.example.test", "https://user:pass@example.test", "https://example.test/#fragment"}) {
            p.setAuthUrl(URI.create(value));
            assertThrows(IllegalStateException.class, p::validate);
        }
        p = properties(); p.setProfessionalHeader("x-authorization-server");
        assertThrows(IllegalStateException.class, p::validate);
        p = properties(); p.setTokenHeader("Content-Type");
        assertThrows(IllegalStateException.class, p::validate);
        p = properties(); p.setTokenHeader("Test\r\nInjected");
        assertThrows(IllegalStateException.class, p::validate);
        p = properties(); p.setRequestTimeout(Duration.ZERO);
        assertThrows(IllegalStateException.class, p::validate);
        p = properties(); p.setTokenRefreshMargin(Duration.ofSeconds(-1));
        assertThrows(IllegalStateException.class, p::validate);
    }

    @Test void missingFilesAndWrongPasswordProduceSafeErrors() throws Exception {
        var p = properties();
        var ex = assertThrows(RndsCommunicationException.class, () -> new RndsHttpConfig().loadSslContext(p));
        assertEquals(RndsCommunicationException.Kind.CONFIGURATION, ex.getKind());
        assertFalse(ex.getMessage().contains(temp.toString()));
        assertNull(ex.getCause());
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, "correct-password".toCharArray());
        try (var out = Files.newOutputStream(p.getCertificateFile())) { store.store(out, "correct-password".toCharArray()); }
        Files.writeString(p.getPasswordFile(), "wrong-password");
        ex = assertThrows(RndsCommunicationException.class, () -> new RndsHttpConfig().loadSslContext(p));
        assertFalse(ex.getMessage().contains("wrong-password"));
        Files.writeString(p.getPasswordFile(), "correct-password");
        assertThrows(RndsCommunicationException.class, () -> new RndsHttpConfig().loadSslContext(p)); // No private key.
    }

    @Test void loadsRealPkcs12WithFinalNewlineAndKeepsRedirectsDisabled() throws Exception {
        var p = properties();
        Path keytool = Path.of(System.getProperty("java.home"), "bin",
            System.getProperty("os.name").startsWith("Windows") ? "keytool.exe" : "keytool");
        var process = new ProcessBuilder(keytool.toString(), "-genkeypair", "-alias", "synthetic",
            "-keyalg", "RSA", "-keysize", "2048", "-validity", "2",
            "-dname", "CN=localhost", "-storetype", "PKCS12", "-keystore", p.getCertificateFile().toString(),
            "-storepass", "synthetic-password", "-noprompt").redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), output);
        Files.writeString(p.getPasswordFile(), "synthetic-password\r\n");
        HttpClient client = new RndsHttpConfig().rndsHttpClient(p);
        assertEquals(HttpClient.Redirect.NEVER, client.followRedirects());
        assertEquals(Duration.ofSeconds(15), client.connectTimeout().orElseThrow());
        assertNotNull(client.sslContext());
    }
}
