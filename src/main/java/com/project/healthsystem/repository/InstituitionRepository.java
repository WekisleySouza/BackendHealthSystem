package com.project.healthsystem.repository;

import com.project.healthsystem.model.Instituition;
import java.util.List;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface InstituitionRepository extends CatalogImportRepository<Instituition>, JpaSpecificationExecutor<Instituition> {
    List<Instituition> findTop2ByCnes(String code);
}
