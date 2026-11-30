package com.project.healthsystem.service.rira.dto;

import com.project.healthsystem.model.*;
import java.time.LocalDateTime;
import java.util.List;

/** Immutable snapshot of the current appointment, not a historical reconstruction. */
public record RiraBundleData(
    long appointmentId, Status status, Priority priority, RequestCharacter requestCharacter,
    CareModality modality, String patientIdentifier, String procedureCode,
    String requestingCnes, String regulatingCnes, String authorCnes, String executingCnes,
    String executingCbo, String clinicalReasonSystem, String clinicalReasonCode,
    LocalDateTime requestedAt, LocalDateTime scheduledAt, LocalDateTime scheduledEndAt,
    LocalDateTime performedAt, List<StatusEvent> history
) {
    public RiraBundleData { history = history == null ? List.of() : List.copyOf(history); }
    /** Ordered newest first by recordedAt and id, matching the repository query. */
    public record StatusEvent(Status previousStatus, Status newStatus, LocalDateTime occurredAt, String statusChangeCnes) {}
}
