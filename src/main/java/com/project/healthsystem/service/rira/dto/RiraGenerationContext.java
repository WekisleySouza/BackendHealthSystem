package com.project.healthsystem.service.rira.dto;

import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

public record RiraGenerationContext(String requesterIdentifier, UUID documentId,
                                    Instant generatedAt, ZoneId zoneId) {}
