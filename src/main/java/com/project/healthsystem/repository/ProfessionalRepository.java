package com.project.healthsystem.repository;

import com.project.healthsystem.model.Professional;
import com.project.healthsystem.repository.projections.simplified_lists.ProfessionalSimplifiedInfoProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.List;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface ProfessionalRepository extends CatalogImportRepository<Professional>, JpaSpecificationExecutor<Professional> {
    List<Professional> findTop2ByCns(String code);

    Page<ProfessionalSimplifiedInfoProjection> getAllBy(Pageable page);

    boolean existsByPersonCpf(String cpf);

    @Query("SELECT COUNT(p) FROM Professional p")
    Long countProfessionals();
}
