package com.project.healthsystem.repository.projections;

import com.project.healthsystem.model.*;
import org.springframework.beans.factory.annotation.Value;

import java.time.LocalDateTime;

public interface AppointmentGetByIdProjection {

    long getId();
    CareModality getCareModality();
    RequestCharacter getRequestCharacter();
    String getClinicalReasonSystem();
    String getClinicalReasonCode();
    LocalDateTime getRequestedAt();
    String getExecutingCbo();
    Status getStatus();
    String getNotes();
    Priority getPriorit();
    boolean getIsReturn();
    LocalDateTime getScheduledAt();
    LocalDateTime getScheduledEndAt();
    LocalDateTime getPerformedAt();
    LocalDateTime getCreatedAt();
    LocalDateTime getSchedulingForecast();

    ServiceTypeInfo getServiceType();
    ProfessionalInfo getResponsibleProfessional();
    ProfessionalInfo getRequestingProfessional();
    InstituitionInfo getInstituition();
    InstituitionInfo getRequestingInstituition();
    InstituitionInfo getRegulatingInstituition();
    InstituitionInfo getAuthorInstituition();
    InstituitionInfo getExecutingInstituition();
    EmployeeInfo getEmployee();
    PatientInfo getPatient();
    AgreementInfo getAgreement();

    default String getAgreementNameSafe(){
        return getAgreement() != null
            ? getAgreement().getName()
            : null;
    }

    default Long getResponsibleProfessionalIdSafe(){
        return getResponsibleProfessional() != null
            ? getResponsibleProfessional().getId()
            : null;
    }

    default String getResponsibleProfessionalNameSafe(){
        return getResponsibleProfessional() != null
            ? getResponsibleProfessional().getPerson() != null
              ? getResponsibleProfessional().getPerson().getName()
              : null
            : null;
    }

    default Long getRequestingProfessionalIdSafe(){
        return getRequestingProfessional() != null
            ? getRequestingProfessional().getId()
            : null;
    }

    default String getRequestingProfessionalNameSafe(){
        return getRequestingProfessional() != null
            ? getRequestingProfessional().getPerson() != null
                ? getRequestingProfessional().getPerson().getName()
                : null
            : null;
    }

    default Long getInstituitionIdSafe(){
        return getInstituition() != null
            ? getInstituition().getId()
            : null;
    }

    default String getInstituitionNameSafe(){
        return getInstituition() != null
            ? getInstituition().getName()
            : null;
    }

    interface InstituitionInfo {
        Long getId();
        String getName();
    }

    interface ServiceTypeInfo {
        long getId();
    CareModality getCareModality();
    RequestCharacter getRequestCharacter();
    String getClinicalReasonSystem();
    String getClinicalReasonCode();
    LocalDateTime getRequestedAt();
    String getExecutingCbo();
        String getName();
        ServiceTypes getType();
        @Value("#{target.categoryGroup != null ? target.categoryGroup.id : null}")
        Long getCategoryGroupId();
        @Value("#{target.categoryGroup != null ? target.categoryGroup.name : null}")
        String getCategoryGroupName();
    }

    interface ProfessionalInfo {
        long getId();
    CareModality getCareModality();
    RequestCharacter getRequestCharacter();
    String getClinicalReasonSystem();
    String getClinicalReasonCode();
    LocalDateTime getRequestedAt();
    String getExecutingCbo();
        PersonInfo getPerson();
    }

    interface EmployeeInfo {
        long getId();
    CareModality getCareModality();
    RequestCharacter getRequestCharacter();
    String getClinicalReasonSystem();
    String getClinicalReasonCode();
    LocalDateTime getRequestedAt();
    String getExecutingCbo();
        PersonInfo getPerson();
    }

    interface PatientInfo {
        long getId();
    CareModality getCareModality();
    RequestCharacter getRequestCharacter();
    String getClinicalReasonSystem();
    String getClinicalReasonCode();
    LocalDateTime getRequestedAt();
    String getExecutingCbo();
        PersonInfo getPerson();
    }

    interface PersonInfo {
        String getName();
    }

    interface AgreementInfo {
        String getName();
    }
}
