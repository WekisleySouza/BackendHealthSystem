package com.project.healthsystem.service.rira.dto;

import java.util.List;

public record RiraValidationResult(Status status, String profileVersion, List<Message> messages) {
    public static final String PROFILE_VERSION = "br.gov.saude.rira.fhir#1.0.0-release";
    public RiraValidationResult { messages = List.copyOf(messages); }
    public enum Status { VALID, INVALID, INCOMPLETE, NOT_RUN }
    public enum Severity { INFORMATION, WARNING, ERROR, FATAL }
    public record Message(Severity severity, String code, String location, String message) {}
    public boolean valid() { return status == Status.VALID; }
    public static RiraValidationResult notRun() {
        return new RiraValidationResult(Status.NOT_RUN, PROFILE_VERSION, List.of());
    }
}
