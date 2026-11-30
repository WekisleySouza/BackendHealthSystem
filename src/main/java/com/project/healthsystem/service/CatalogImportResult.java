package com.project.healthsystem.service;

public record CatalogImportResult<T>(T record, boolean created) {}
