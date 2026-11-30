package com.project.healthsystem.controller.dto.basic_requests;

import io.swagger.v3.oas.annotations.media.Schema;

public record SigtapImportRequestDTO(
    @Schema(description = "Tipo de serviço no Vitalya.", allowableValues = {"Exame", "Especialidade"},
        requiredMode = Schema.RequiredMode.REQUIRED, example = "Exame") String type
) {}
