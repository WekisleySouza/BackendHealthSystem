package com.project.healthsystem.service;

import com.project.healthsystem.exceptions.DuplicatedRegisterException;
import com.project.healthsystem.exceptions.InvalidDataException;
import java.util.List;
import java.util.Optional;

final class CatalogImportFields {
    private CatalogImportFields() {}

    static Optional<String> text(String value) {
        return Optional.ofNullable(value).map(String::strip)
            .filter(s -> !s.isEmpty() && !"null".equalsIgnoreCase(s));
    }

    static String code(String value, int digits, String field) {
        return text(value).filter(s -> s.matches("[0-9]{" + digits + "}"))
            .orElseThrow(() -> new InvalidDataException(field + " inválido no catálogo."));
    }

    static String name(String local, String source) {
        return text(source).or(() -> text(local))
            .orElseThrow(() -> new InvalidDataException("O registro precisa ter um nome."));
    }

    static <T> Optional<T> single(List<T> rows, String field) {
        if (rows.size() > 1) {
            throw new DuplicatedRegisterException("Mais de um cadastro no Vitalya possui o mesmo " + field + ".");
        }
        return rows.stream().findFirst();
    }
}
