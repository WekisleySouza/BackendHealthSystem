package com.project.healthsystem.controller.dto.rira;

import io.swagger.v3.oas.annotations.media.Schema;

public record RiraPreviewIssueDTO(
    @Schema(description = "Código da pendência, como MISSING_DATA, INVALID_IDENTIFIER ou INCOMPLETE_HISTORY.", example = "MISSING_DATA") String code,
    @Schema(description = "Campo relacionado à pendência no atendimento ou na configuração.", example = "performedAt") String field,
    @Schema(description = "Explicação da pendência para orientar a correção.", example = "Informe a data real de execução.") String message
) {}
