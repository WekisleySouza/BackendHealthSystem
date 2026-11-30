package com.project.healthsystem.config;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.context.support.IValidationSupport;
import ca.uhn.fhir.validation.FhirValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hl7.fhir.common.hapi.validation.support.*;
import org.hl7.fhir.common.hapi.validation.validator.FhirInstanceValidator;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import java.io.IOException;
import java.security.*;
import java.util.HexFormat;

@Configuration
public class RiraValidationConfig {
    public record Engine(FhirValidator validator, IValidationSupport support) {}

    // The first validation loads profiles once. No remote terminology service or package resolver.
    @Bean
    @Lazy
    public Engine riraValidationEngine() throws IOException, NoSuchAlgorithmException {
        var context = FhirContext.forR4();
        var packages = new NpmPackageValidationSupport(context);
        var mapper = new ObjectMapper();
        try (var input = new ClassPathResource("fhir/packages.json").getInputStream()) {
            var manifest = mapper.readTree(input);
            if (!"4.0.1".equals(manifest.path("fhirVersion").asText()) ||
                !"1.0.0-release".equals(manifest.path("riraVersion").asText()) ||
                manifest.path("packages").size() != 4) throw new IOException("Invalid RIRA package manifest");
            for (var entry : manifest.path("packages")) {
                String file = entry.path("file").asText();
                if (!file.matches("[a-zA-Z0-9.\\-]+\\.tgz")) throw new IOException("Invalid package path");
                var resource = new ClassPathResource("fhir/" + file);
                var digest = MessageDigest.getInstance("SHA-256");
                try (var data = resource.getInputStream()) {
                    byte[] buffer = new byte[8192]; int count;
                    while ((count = data.read(buffer)) != -1) digest.update(buffer, 0, count);
                }
                if (!HexFormat.of().formatHex(digest.digest()).equals(entry.path("sha256").asText()))
                    throw new IOException("RIRA package checksum mismatch: " + file);
                packages.loadPackageFromClasspath("/fhir/" + file);
            }
        }
        var chain = new ValidationSupportChain(packages,
            new CommonCodeSystemsTerminologyService(context), new InMemoryTerminologyServerValidationSupport(context));
        var instance = new FhirInstanceValidator(chain);
        instance.setErrorForUnknownProfiles(true);
        instance.setAnyExtensionsAllowed(false);
        instance.setNoTerminologyChecks(false);
        var validator = context.newValidator();
        validator.registerValidatorModule(instance);
        return new Engine(validator, chain);
    }
}
