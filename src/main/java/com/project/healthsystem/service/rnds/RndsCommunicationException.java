package com.project.healthsystem.service.rnds;

/** Safe message only: never wrap request headers, certificate passwords or remote response bodies. */
public class RndsCommunicationException extends RuntimeException {
    public enum Kind { DISABLED, CONFIGURATION, AUTHENTICATION, INVALID_TOKEN_RESPONSE,
        UNAVAILABLE, INVALID_BUNDLE, INVALID_PROFESSIONAL, RESULT_UNKNOWN }
    private final Kind kind;
    public RndsCommunicationException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }
    public Kind getKind() { return kind; }
}
