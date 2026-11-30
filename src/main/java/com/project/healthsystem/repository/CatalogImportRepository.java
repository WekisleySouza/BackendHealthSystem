package com.project.healthsystem.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.query.Param;

@NoRepositoryBean
public interface CatalogImportRepository<T> extends JpaRepository<T, Long> {
    // A destination row may not exist yet. Serialize imports by natural key until commit.
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(:key, 0))", nativeQuery = true)
    int lockImportKey(@Param("key") String key);
}
