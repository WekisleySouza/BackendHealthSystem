package com.project.healthsystem.model;

import com.project.healthsystem.model.abstractions.BasicEntityAbstraction;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "consultation")
@Data
@NoArgsConstructor
public class Appointment extends BasicEntityAbstraction {

    @Column(name = "notes")
    private String notes;
    @Enumerated(EnumType.STRING)
    private CareModality careModality;
    @Enumerated(EnumType.STRING)
    private RequestCharacter requestCharacter;
    @Column(length = 20)
    private String clinicalReasonSystem;
    @Column(length = 20)
    private String clinicalReasonCode;
    private LocalDateTime requestedAt;
    @Column(length = 6)
    private String executingCbo;
    @Enumerated(EnumType.STRING)
    @Column(name="priorit")
    private Priority priorit;
    @Enumerated(EnumType.STRING)
    @Column(name="status")
    private Status status;
    @Column(name="is_return")
    private boolean isReturn;
    @Column(name = "scheduling_forecast")
    private LocalDateTime schedulingForecast;
    @Column(name="scheduled_at")
    private LocalDateTime scheduledAt;
    @Column(name = "scheduled_end_at")
    private LocalDateTime scheduledEndAt;
    @Column(name = "performed_at")
    private LocalDateTime performedAt;

    @ManyToOne
    private Agreement agreement;
    @ManyToOne
    private Instituition instituition;
    @ManyToOne
    @JoinColumn(name = "requesting_instituition_id")
    private Instituition requestingInstituition;
    @ManyToOne
    @JoinColumn(name = "regulating_instituition_id")
    private Instituition regulatingInstituition;
    @ManyToOne
    @JoinColumn(name = "author_instituition_id")
    private Instituition authorInstituition;
    @ManyToOne
    @JoinColumn(name = "executing_instituition_id")
    private Instituition executingInstituition;
    @ManyToOne
    private ServiceType serviceType;
    @ManyToOne
    private Professional requestingProfessional;
    @ManyToOne
    private Professional responsibleProfessional;
    @ManyToOne
    private Employee employee;
    @ManyToOne
    private Patient patient;

    public String getAgreementName(){
        if(this.agreement != null){
            return agreement.getName();
        }
        return "";
    }

    public Long getAgreementId(){
        if(this.agreement != null){
            return agreement.getId();
        }
        return null;
    }

    public String getInstituitionName(){
        if(this.instituition != null){
            return instituition.getName();
        }
        return "";
    }

    public Long getInstituitionId(){
        if(this.instituition != null){
            return instituition.getId();
        }
        return null;
    }

    public String getResponsibleProfessionalName(){
        if(this.responsibleProfessional != null){
            return responsibleProfessional.getPerson().getName();
        }
        return "";
    }

    public Long getResponsibleProfessionalId(){
        if(this.responsibleProfessional != null){
            return responsibleProfessional.getId();
        }
        return null;
    }

    public String getRequestingProfessionalName(){
        if(this.requestingProfessional != null){
            return requestingProfessional.getPerson().getName();
        }
        return "";
    }

    public Long getRequestingProfessionalId(){
        if(this.requestingProfessional != null){
            return requestingProfessional.getId();
        }
        return null;
    }

    public String getEmployeeName(){
        if(this.employee != null){
            return this.employee.getPerson().getName();
        }
        return "";
    }

    public String getPatientName(){
        if(this.patient != null){
            return patient.getPerson().getName();
        }
        return "";
    }

    public String getServiceTypeName(){
        if(this.serviceType != null){
            return serviceType.getName();
        }
        return "";
    }

    public String getServiceTypeCategoryGroupName(){
        if(this.serviceType != null){
            return serviceType.getCategoryGroupName();
        }
        return "";
    }

    public String getInstituitionNameSafe() {
        return this.instituition != null ? this.instituition.getName() : null;
    }

    public String getInstituitionCepSafe() {
        return this.instituition != null ? this.instituition.getCep() : null;
    }

    public String getInstituitionCityNameSafe() {
        return this.instituition != null ? this.instituition.getCityName() : null;
    }

    public String getInstituitionAddressSafe() {
        return this.instituition != null ? this.instituition.getAddress() : null;
    }

    public String getInstituitionPhoneSafe() {
        return this.instituition != null ? this.instituition.getPhone() : null;
    }

    public String getInstituitionLinkLogoSafe() {
        return this.instituition != null ? this.instituition.getLinkLogo() : null;
    }
}
