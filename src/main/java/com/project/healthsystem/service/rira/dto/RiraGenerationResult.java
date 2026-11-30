package com.project.healthsystem.service.rira.dto;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;

/** A generated preview is not a declaration of FHIR validity or RNDS authorization. */
public record RiraGenerationResult(long appointmentId, ObjectNode bundle, List<Issue> issues, RiraValidationResult validation) {
    public RiraGenerationResult { issues = List.copyOf(issues); }
    public RiraGenerationResult(long appointmentId, ObjectNode bundle, List<Issue> issues) {
        this(appointmentId, bundle, issues, RiraValidationResult.notRun());
    }
    public record Issue(String code, String field, String message) {}
}
