package com.project.healthsystem.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "rnds")
public class RndsProperties {
    public enum Environment { HOMOLOGATION, PRODUCTION }
    public enum ProfessionalIdentifier { CPF, CNS, CPF_OR_CNS }
    private boolean enabled;
    private boolean headersConfirmed;
    private Environment environment = Environment.HOMOLOGATION;
    private URI authUrl;
    private URI bundleUrl;
    private Path certificateFile;
    private Path passwordFile;
    private Duration connectTimeout = Duration.ofSeconds(15);
    private Duration requestTimeout = Duration.ofSeconds(60);
    private Duration tokenRefreshMargin = Duration.ofSeconds(60);
    private String tokenHeader = "X-Authorization-Server";
    private String professionalHeader = "Authorization";
    private ProfessionalIdentifier professionalIdentifier = ProfessionalIdentifier.CPF_OR_CNS;

    public void validate() {
        require(environment != null && professionalIdentifier != null);
        validateUrl(authUrl);
        validateUrl(bundleUrl);
        require(certificateFile != null && passwordFile != null);
        require(connectTimeout != null && !connectTimeout.isNegative() && !connectTimeout.isZero());
        require(requestTimeout != null && !requestTimeout.isNegative() && !requestTimeout.isZero());
        require(tokenRefreshMargin != null && !tokenRefreshMargin.isNegative());
        validateHeader(tokenHeader);
        validateHeader(professionalHeader);
        require(!tokenHeader.equalsIgnoreCase(professionalHeader));
    }

    private void validateUrl(URI uri) {
        require(uri != null && "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
            && uri.getUserInfo() == null && uri.getFragment() == null && uri.getQuery() == null);
    }

    private void validateHeader(String value) {
        require(value != null && value.matches("[A-Za-z][A-Za-z0-9-]*")
            && !Set.of("host", "content-length", "content-type", "accept", "connection",
                "expect", "upgrade", "cookie").contains(value.toLowerCase(java.util.Locale.ROOT)));
    }

    private void require(boolean condition) {
        if (!condition) throw new IllegalStateException("Configuração RNDS inválida. Confira URLs HTTPS, arquivos, headers e prazos.");
    }
}
