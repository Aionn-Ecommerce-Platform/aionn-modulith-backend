package com.aionn.catalog.infrastructure.persistence.repository.brand;

import com.aionn.catalog.infrastructure.persistence.entity.BrandEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BrandRepository extends JpaRepository<BrandEntity, String> {

    boolean existsByNameIgnoreCase(String name);

    @Query("""
            SELECT b FROM BrandEntity b
            WHERE (:search IS NULL OR LOWER(b.name) LIKE :search)
              AND (:status IS NULL OR b.status = :status)
            """)
    Page<BrandEntity> search(@Param("search") String search,
            @Param("status") String status,
            Pageable pageable);

    @Query("""
            SELECT COUNT(b) FROM BrandEntity b
            WHERE (:search IS NULL OR LOWER(b.name) LIKE :search)
              AND (:status IS NULL OR b.status = :status)
            """)
    long countSearch(@Param("search") String search,
            @Param("status") String status);
}
