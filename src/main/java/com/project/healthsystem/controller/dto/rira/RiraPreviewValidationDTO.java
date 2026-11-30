package com.project.healthsystem.controller.dto.rira;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record RiraPreviewValidationDTO(
    @Schema(description = "VALID: validação local concluída sem erros; pode conter recomendações. INVALID: documento com erros. INCOMPLETE: alguma checagem não foi concluída. NOT_RUN: validação não executada porque a geração foi impedida. Nenhum estado confirma recebimento pela RNDS.", allowableValues = {"VALID", "INVALID", "INCOMPLETE", "NOT_RUN"}, example = "NOT_RUN") String status,
    @Schema(description = "Identificação e versão do pacote RIRA usado na validação local.", example = "br.gov.saude.rira.fhir#1.0.0-release") String profileVersion,
    @Schema(description = "Mensagens da validação estrutural e terminológica; pode conter avisos mesmo com status VALID.") List<RiraPreviewMessageDTO> messages
) {}
