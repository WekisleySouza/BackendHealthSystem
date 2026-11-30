package com.project.healthsystem.controller.dto.rira;

import io.swagger.v3.oas.annotations.media.Schema;

public record RiraPreviewMessageDTO(
    @Schema(description = "Gravidade da mensagem: informação, aviso, erro ou falha fatal.", allowableValues = {"INFORMATION", "WARNING", "ERROR", "FATAL"}, example = "ERROR") String severity,
    @Schema(description = "Código da checagem local ou FHIR_VALIDATION para mensagens do motor FHIR.", example = "UNRESOLVED_REFERENCE") String code,
    @Schema(description = "Caminho do elemento no documento, quando disponível.", example = "Bundle.entry", nullable = true) String location,
    @Schema(description = "Descrição do problema ou recomendação. Mensagens do HAPI podem estar em inglês.") String message
) {}
