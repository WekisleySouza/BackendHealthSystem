package com.project.healthsystem.controller.dto.rira;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "Prévia local do RIRA; não representa envio nem autorização da RNDS.")
public record RiraPreviewResponseDTO(
    @Schema(description = "ID do atendimento no Vitalya.", example = "42") long appointmentId,
    @Schema(description = "Documento FHIR Bundle gerado. Null quando pendências impedem a geração. Pode existir mesmo com validação INVALID ou INCOMPLETE.", type = "object", implementation = Object.class, nullable = true) ObjectNode bundle,
    @Schema(description = "Pendências dos dados do atendimento. Lista vazia quando a geração foi possível.") List<RiraPreviewIssueDTO> issues,
    @Schema(description = "Resultado da validação local contra os perfis oficiais fixados.") RiraPreviewValidationDTO validation
) {}
