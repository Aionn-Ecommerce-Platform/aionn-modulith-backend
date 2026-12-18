package com.aionn.recommendation.infrastructure.persistence.repository;

import com.aionn.recommendation.infrastructure.persistence.entity.ProductPopularityEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;






public interface ProductPopularityRepository
        extends JpaRepository<ProductPopularityEntity, String> {

    @Query(value = """
            SELECT * FROM recommendation_popularity
            ORDER BY popularity_score DESC, product_id
            LIMIT :limit
            """, nativeQuery = true)
    List<ProductPopularityEntity> findTop(@Param("limit") int limit);

    List<ProductPopularityEntity> findByProductIdIn(Collection<String> productIds);
}
