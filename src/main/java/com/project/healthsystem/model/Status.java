package com.project.healthsystem.model;

import com.project.healthsystem.exceptions.InvalidDataException;

public enum Status {
    PRE_SCHEDULED("Pré agendado"),
    COMPLETED("Completo"),
    CANCELED("Cancelado"),
    EXCUSED_ABSENSE("Falta justificada"),
    UNJUSTIFIED_ABSENSE("Falta não justificada"),
    NO_SHOW("Paciente faltou"),
    SCHEDULED("Agendado"),
    PENDING_SCHEDULING("Sem agendamento"),
    OVERDUE("Atrasado"),
    RETURNED_TO_PATIENT("Devolvido para o paciente");

    private final String label;

    Status(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static Status fromLabel(String label) {
        for (Status s : values()) {
            if (s.getLabel().equalsIgnoreCase(label)) {
                return s;
            }
        }
        throw new InvalidDataException("Status inválido: " + label);
    }
}
