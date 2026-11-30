package com.project.healthsystem.service.rira;

import com.project.healthsystem.exceptions.InvalidDataException;
import com.project.healthsystem.model.CareModality;
import com.project.healthsystem.model.Priority;
import com.project.healthsystem.model.RequestCharacter;
import com.project.healthsystem.model.Status;
import org.springframework.stereotype.Component;

/** Pure conversions for RIRA; does not change appointments or validate a complete Bundle. */
@Component
public class RiraCodeMapper {
    public static final String REGULATION_STATUS_SYSTEM =
        "http://www.saude.gov.br/fhir/r4/CodeSystem/BRStatusRegulacaoAssistencial";
    public static final String PRIORITY_SYSTEM = "http://hl7.org/fhir/request-priority";
    public static final String MODALITY_SYSTEM =
        "http://www.saude.gov.br/fhir/r4/CodeSystem/BRModalidadeAssistencial";

    public record Coding(String system, String code) {}

    // regulationStatus belongs to Composition.event.code, not Composition.status.
    public record StatusCodes(Coding regulationStatus, String appointmentStatus, String serviceRequestStatus) {}

    public StatusCodes mapStatus(Status status) {
        if (status == null) throw new InvalidDataException("Informe o status do atendimento para a conversão RIRA!");
        return switch (status) {
            case PENDING_SCHEDULING, PRE_SCHEDULED -> statuses("pending", "proposed", "active");
            case SCHEDULED, OVERDUE -> statuses("booked", "booked", "active");
            case COMPLETED -> statuses("attended", "fulfilled", "completed");
            case CANCELED -> statuses("cancelled", "cancelled", "revoked");
            case EXCUSED_ABSENSE, UNJUSTIFIED_ABSENSE, NO_SHOW -> statuses("absence", "noshow", "completed");
            case RETURNED_TO_PATIENT -> statuses("returned-to-requester", "waitlist", "on-hold");
        };
    }

    public Coding mapPriority(Priority priority, RequestCharacter requestCharacter) {
        if (priority == null) throw new InvalidDataException("Informe a prioridade do atendimento para a conversão RIRA!");
        RequestCharacter expected = switch (priority) {
            case ELECTIVE, PRIORITY -> RequestCharacter.ELECTIVE;
            case URGENT -> RequestCharacter.URGENT;
        };
        if (requestCharacter != null && requestCharacter != expected) {
            throw new InvalidDataException("Caráter da solicitação incompatível com a prioridade para o RIRA: "
                + priority.getLabel() + " corresponde a " + expected.getLabel() + "!");
        }
        return new Coding(PRIORITY_SYSTEM, switch (expected) {
            case ELECTIVE -> "routine";
            case URGENT -> "urgent";
        });
    }

    public Coding mapCareModality(CareModality modality) {
        if (modality == null) throw new InvalidDataException("Informe a modalidade assistencial para a conversão RIRA!");
        return new Coding(MODALITY_SYSTEM, switch (modality) {
            case AMBULATORY -> "09";
            case HOSPITAL -> "04";
        });
    }

    private StatusCodes statuses(String regulation, String appointment, String request) {
        return new StatusCodes(new Coding(REGULATION_STATUS_SYSTEM, regulation), appointment, request);
    }
}
