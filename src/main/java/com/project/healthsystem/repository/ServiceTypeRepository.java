package com.project.healthsystem.repository;

import com.project.healthsystem.model.ServiceType;
import com.project.healthsystem.repository.projections.simplified_lists.ServiceTypeSimplifiedInfoProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.List;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ServiceTypeRepository extends CatalogImportRepository<ServiceType>, JpaSpecificationExecutor<ServiceType> {
    List<ServiceType> findTop2BySigtapCode(String code);

    Page<ServiceTypeSimplifiedInfoProjection> getAllBy(Pageable page);

}
