package com.project.healthsystem.service.rira;

import com.project.healthsystem.config.RiraProperties;
import com.project.healthsystem.exceptions.NotFoundException;
import com.project.healthsystem.model.Instituition;
import com.project.healthsystem.repository.*;
import com.project.healthsystem.service.rira.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class RiraBundleService {
    private final AppointmentRepository appointmentRepository;
    private final AppointmentStatusHistoryRepository historyRepository;
    private final RiraBundleGenerator generator;
    private final RiraProperties properties;
    private final RiraBundleValidator bundleValidator;

    // A separate snapshot avoids mixing appointment data and history from concurrent updates.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, propagation = Propagation.REQUIRES_NEW)
    public RiraGenerationResult generatePreview(long appointmentId) {
        var a = appointmentRepository.findRiraById(appointmentId)
            .orElseThrow(() -> new NotFoundException("Atendimento não encontrado!"));
        ZoneId zone;
        try { zone = ZoneId.of(properties.getZoneId()); }
        catch (DateTimeException | NullPointerException ex) {
            return new RiraGenerationResult(appointmentId, null, List.of(
                new RiraGenerationResult.Issue("INVALID_CONFIGURATION", "rira.zone-id", "Fuso horário inválido.")));
        }
        var patient = a.getPatient();
        String identifier = patient == null ? null : patient.getCns();
        if (identifier == null || identifier.isBlank())
            identifier = patient == null || patient.getPerson() == null ? null : patient.getPerson().getCpf();
        var history = historyRepository.findByAppointmentIdOrderByRecordedAtDescIdDesc(appointmentId).stream()
            .map(h -> new RiraBundleData.StatusEvent(h.getPreviousStatus(), h.getNewStatus(), h.getOccurredAt(), h.getStatusChangeCnes())).toList();
        var data = new RiraBundleData(a.getId(), a.getStatus(), a.getPriorit(), a.getRequestCharacter(),
            a.getCareModality(), identifier, a.getServiceType() == null ? null : a.getServiceType().getSigtapCode(),
            cnes(a.getRequestingInstituition()), cnes(a.getRegulatingInstituition()), cnes(a.getAuthorInstituition()),
            cnes(a.getExecutingInstituition()), a.getExecutingCbo(), a.getClinicalReasonSystem(), a.getClinicalReasonCode(),
            a.getRequestedAt(), a.getScheduledAt(), a.getScheduledEndAt(), a.getPerformedAt(), history);
        var generated = generator.generate(data, new RiraGenerationContext(properties.getRequesterIdentifier(),
            UUID.randomUUID(), Instant.now(), zone));
        if (generated.bundle() == null) return generated;
        return new RiraGenerationResult(generated.appointmentId(), generated.bundle(), generated.issues(),
            bundleValidator.validate(generated.bundle()));
    }

    private String cnes(Instituition institution) { return institution == null ? null : institution.getCnes(); }
}
