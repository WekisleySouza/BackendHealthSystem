package com.project.healthsystem.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "rira")
public class RiraProperties {
    // Set RIRA_REQUESTER_IDENTIFIER to the identifier assigned by RNDS, not a CNES.
    private String requesterIdentifier;
    private String zoneId = "America/Sao_Paulo";
}
