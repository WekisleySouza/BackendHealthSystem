package com.project.healthsystem.controller.mappers;

import com.project.healthsystem.controller.dto.rira.*;
import com.project.healthsystem.service.rira.dto.*;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public abstract class RiraPreviewMapper {
    public abstract RiraPreviewResponseDTO toDto(RiraGenerationResult result);
    public abstract RiraPreviewIssueDTO toDto(RiraGenerationResult.Issue issue);
    public abstract RiraPreviewValidationDTO toDto(RiraValidationResult validation);
    public abstract RiraPreviewMessageDTO toDto(RiraValidationResult.Message message);
}
