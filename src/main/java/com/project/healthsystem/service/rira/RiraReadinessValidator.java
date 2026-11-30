package com.project.healthsystem.service.rira;

import com.project.healthsystem.exceptions.InvalidDataException;
import com.project.healthsystem.model.Status;
import com.project.healthsystem.service.rira.dto.*;
import com.project.healthsystem.service.rira.dto.RiraGenerationResult.Issue;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;

@Component
@RequiredArgsConstructor
public class RiraReadinessValidator {
    private static final String BASE = "http://www.saude.gov.br/fhir/r4/";
    private final RiraCodeMapper codes;
    public record Check(List<Issue> issues, RiraCodeMapper.StatusCodes status,
                        RiraCodeMapper.Coding priority, RiraCodeMapper.Coding modality,
                        String reasonSystem, boolean reasonPresent, RiraBundleData.StatusEvent entryEvent) {}
    public Check validate(RiraBundleData d, RiraGenerationContext context) {
        Objects.requireNonNull(d, "data");
        Objects.requireNonNull(context, "context");
        var issues = new ArrayList<Issue>();
        digits(context.requesterIdentifier(), "[0-9]+", "rira.requester-identifier", issues);
        if (context.documentId() == null || context.generatedAt() == null || context.zoneId() == null)
            issue(issues, "INVALID_CONTEXT", "context", "Informe identificador, instante de geração e fuso horário.");
        digits(d.patientIdentifier(), "([0-9]{11}|[0-9]{15})", "patient.identifier", issues);
        digits(d.procedureCode(), "[0-9]{10}", "serviceType.sigtapCode", issues);
        digits(d.requestingCnes(), "[0-9]{7}", "requestingInstituition.cnes", issues);
        digits(d.authorCnes(), "[0-9]{7}", "authorInstituition.cnes", issues);
        if (present(d.regulatingCnes())) digits(d.regulatingCnes(), "[0-9]{7}", "regulatingInstituition.cnes", issues);
        if (present(d.executingCbo())) digits(d.executingCbo(), "[0-9]{6}", "executingCbo", issues);
        RiraCodeMapper.StatusCodes status = null;
        RiraCodeMapper.Coding priority = null, modality = null;
        try { status = codes.mapStatus(d.status()); }
        catch (InvalidDataException ex) { issue(issues, "INVALID_STATUS", "status", ex.getMessage()); }
        try { priority = codes.mapPriority(d.priority(), d.requestCharacter()); }
        catch (InvalidDataException ex) { issue(issues, "INVALID_PRIORITY", "priorit", ex.getMessage()); }
        try { modality = codes.mapCareModality(d.modality()); }
        catch (InvalidDataException ex) { issue(issues, "INVALID_MODALITY", "careModality", ex.getMessage()); }
        String regulation = status == null ? "" : status.regulationStatus().code();
        boolean pending = regulation.equals("pending");
        boolean scheduled = Set.of("booked", "attended", "absence").contains(regulation);
        boolean reasonPresent = present(d.clinicalReasonCode()) || present(d.clinicalReasonSystem());
        String reasonSystem = switch (Objects.toString(d.clinicalReasonSystem(), "")) {
            case "CID-10" -> BASE + "CodeSystem/BRCID10";
            case "CIAP-2" -> BASE + "CodeSystem/BRCIAP2";
            default -> null;
        };
        if (reasonPresent && (reasonSystem == null || !present(d.clinicalReasonCode())))
            issue(issues, "INVALID_REASON", "clinicalReason", "Informe código e sistema CID-10 ou CIAP-2 juntos.");
        if (d.requestedAt() == null) issue(issues, "MISSING_DATA", "requestedAt", "Informe a data real da solicitação.");
        else if (d.requestedAt().isAfter(LocalDateTime.of(2025, 1, 1, 1, 0)) && !reasonPresent)
            issue(issues, "MISSING_DATA", "clinicalReason", "Informe o motivo clínico codificado para esta solicitação.");
        if (scheduled) {
            if (d.scheduledAt() == null) issue(issues, "MISSING_DATA", "scheduledAt", "Informe o início do agendamento.");
            if (d.scheduledEndAt() == null) issue(issues, "MISSING_DATA", "scheduledEndAt", "Informe o fim do agendamento.");
            digits(d.executingCnes(), "[0-9]{7}", "executingInstituition.cnes", issues);
        } else if (!pending && present(d.executingCnes())) {
            digits(d.executingCnes(), "[0-9]{7}", "executingInstituition.cnes", issues);
        }
        if (!pending && ((d.scheduledAt() == null) != (d.scheduledEndAt() == null)))
            issue(issues, "INCOMPLETE_PERIOD", "scheduledAt", "Informe início e fim juntos.");
        if (!pending && d.scheduledAt() != null && d.scheduledEndAt() != null && d.scheduledEndAt().isBefore(d.scheduledAt()))
            issue(issues, "INVALID_PERIOD", "scheduledEndAt", "O fim não pode anteceder o início.");
        if (Set.of("attended", "absence").contains(regulation) && d.performedAt() == null)
            issue(issues, "MISSING_DATA", "performedAt", "Informe a data real de execução.");
        var entryEvent = status == null ? null : currentEntryEvent(d, issues);
        if (pending && entryEvent != null && (entryEvent.statusChangeCnes() == null ||
            !entryEvent.statusChangeCnes().matches("[0-9]{7}"))) {
            issue(issues, "INCOMPLETE_HISTORY", "history.statusChangeCnes",
                "O evento de entrada em Pendente precisa do CNES da unidade que realizou a mudança.");
        }
        if (context.zoneId() != null && context.generatedAt() != null) {
            checkDate(d.requestedAt(), "requestedAt", context, true, issues);
            checkDate(entryEvent == null ? null : entryEvent.occurredAt(), "history.occurredAt", context, true, issues);
            if (!pending) {
                checkDate(d.scheduledAt(), "scheduledAt", context, false, issues);
                checkDate(d.scheduledEndAt(), "scheduledEndAt", context, false, issues);
            }
            if (Set.of("attended", "absence").contains(regulation)) checkDate(d.performedAt(), "performedAt", context, true, issues);
        }
        return new Check(List.copyOf(issues), status, priority, modality, reasonSystem, reasonPresent, entryEvent);

    }

    private RiraBundleData.StatusEvent currentEntryEvent(RiraBundleData data, List<Issue> issues) {
        Status expected = data.status();
        String mapped = codes.mapStatus(expected).regulationStatus().code();
        LocalDateTime newerDate = null;
        for (var event : data.history()) {
            if (event.newStatus() != expected || event.occurredAt() == null ||
                (newerDate != null && event.occurredAt().isAfter(newerDate))) break;
            Status previous = event.previousStatus();
            if (previous == null || !mapped.equals(codes.mapStatus(previous).regulationStatus().code()))
                return event;
            expected = previous;
            newerDate = event.occurredAt();
        }
        issue(issues, "INCOMPLETE_HISTORY", "history", "Não foi possível determinar a entrada no status RIRA atual a partir do histórico.");
        return null;
    }

    private void checkDate(LocalDateTime value, String field, RiraGenerationContext c, boolean past, List<Issue> issues) {
        if (value == null) return;
        if (c.zoneId().getRules().getValidOffsets(value).size() != 1)
            issue(issues, "AMBIGUOUS_DATE", field, "Horário inexistente ou ambíguo no fuso configurado.");
        else if (past && value.atZone(c.zoneId()).toInstant().isAfter(c.generatedAt()))
            issue(issues, "FUTURE_DATE", field, "A data não pode estar no futuro.");
    }
    private boolean present(String value) { return value != null && !value.isBlank(); }
    private void digits(String value, String regex, String field, List<Issue> issues) {
        if (value == null || !value.matches(regex)) issue(issues, "INVALID_IDENTIFIER", field, "Identificador ausente ou em formato inválido.");
    }
    private void issue(List<Issue> issues, String code, String field, String message) { issues.add(new Issue(code, field, message)); }
}
