package com.project.healthsystem.config;

import com.project.healthsystem.service.rnds.RndsCommunicationException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.util.Arrays;
import java.util.Collections;

@Configuration
@ConditionalOnProperty(prefix = "rnds", name = "enabled", havingValue = "true")
public class RndsHttpConfig {
    @Bean("rndsClock")
    public Clock rndsClock() { return Clock.systemUTC(); }

    @Bean("rndsHttpClient")
    public HttpClient rndsHttpClient(RndsProperties properties) {
        properties.validate();
        return HttpClient.newBuilder()
            .connectTimeout(properties.getConnectTimeout())
            .followRedirects(HttpClient.Redirect.NEVER)
            .sslContext(loadSslContext(properties))
            .build();
    }

    public SSLContext loadSslContext(RndsProperties properties) {
        char[] password = null;
        byte[] bytes = null;
        try {
            bytes = Files.readAllBytes(properties.getPasswordFile());
            // Remove only a final line ending added by a text editor; preserve password spaces.
            String text = new String(bytes, StandardCharsets.UTF_8);
            if (text.endsWith("\r\n")) text = text.substring(0, text.length() - 2);
            else if (text.endsWith("\n")) text = text.substring(0, text.length() - 1);
            password = text.toCharArray();
            KeyStore store = KeyStore.getInstance("PKCS12");
            try (var in = Files.newInputStream(properties.getCertificateFile())) { store.load(in, password); }
            boolean privateKey = false;
            for (String alias : Collections.list(store.aliases())) {
                if (!store.isKeyEntry(alias)) continue;
                var chain = store.getCertificateChain(alias);
                if (chain == null || chain.length == 0) continue;
                for (var certificate : chain) ((X509Certificate) certificate).checkValidity();
                privateKey = true;
            }
            if (!privateKey) throw new IllegalStateException();
            KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keys.init(store, password);
            SSLContext ssl = SSLContext.getInstance("TLS");
            // Default JVM trust managers retain server certificate and hostname verification.
            ssl.init(keys.getKeyManagers(), null, null);
            return ssl;
        } catch (Exception ex) {
            // Do not attach causes that may contain paths, password or provider details.
            throw new RndsCommunicationException(RndsCommunicationException.Kind.CONFIGURATION,
                "Não foi possível carregar o certificado RNDS. Confira arquivos, senha, chave privada e validade.");
        } finally {
            if (password != null) Arrays.fill(password, '\0');
            if (bytes != null) Arrays.fill(bytes, (byte) 0);
        }
    }
}
