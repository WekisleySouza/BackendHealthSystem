package com.project.healthsystem.service.rnds.dto;

import java.util.List;

/** Internal transport result. HTTP receipt is not proof of final RNDS processing. */
public record RndsResponse(int httpStatus, Status status, String location, String requestId,
                           List<Issue> issues) {
    public RndsResponse { issues = List.copyOf(issues); }
    public enum Status { HTTP_RECEIVED, ACCEPTED_FOR_PROCESSING, REJECTED,
        AUTHENTICATION_FAILED, FORBIDDEN, UNAVAILABLE, UNEXPECTED_RESPONSE, UNKNOWN }
    public record Issue(String severity, String code, String details, String diagnostics,
                        List<String> expression) {
        public Issue { expression = List.copyOf(expression); }
    }
}
