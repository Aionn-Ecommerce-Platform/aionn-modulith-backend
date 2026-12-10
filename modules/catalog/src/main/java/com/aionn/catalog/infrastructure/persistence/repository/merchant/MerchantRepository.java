package com.aionn.catalog.infrastructure.persistence.repository.merchant;

import com.aionn.catalog.infrastructure.persistence.entity.MerchantEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MerchantRepository extends JpaRepository<MerchantEntity, String> {

  Optional<MerchantEntity> findByOwnerId(String ownerId);

  boolean existsByOwnerId(String ownerId);

  long countByStatus(String status);

  @Query("SELECT m.merchantId FROM MerchantEntity m WHERE LOWER(m.name) LIKE :pattern")
  List<String> findIdsByName(@Param("pattern") String pattern, Pageable pageable);

  @Query(value = """
      SELECT to_char(created_at, 'YYYY-MM-DD') AS day, COUNT(*) AS count
        FROM merchants
       WHERE created_at >= :from AND created_at < :to
       GROUP BY to_char(created_at, 'YYYY-MM-DD')
       ORDER BY day
      """, nativeQuery = true)
  List<MerchantSignupCount> countSignupsByDay(@Param("from") Instant from,
      @Param("to") Instant to);

  interface MerchantSignupCount {
    String getDay();

    Long getCount();
  }

  @Query(value = """
      SELECT m.*
        FROM merchants m
       ORDER BY (
                 SELECT COALESCE(SUM(psc.sold_count), 0)
                   FROM products p
                   JOIN product_sold_counters psc ON psc.product_id = p.product_id
                  WHERE p.merchant_id = m.merchant_id
               ) DESC,
               (
                 SELECT COUNT(*)
                   FROM merchant_followers f
                  WHERE f.merchant_id = m.merchant_id
               ) DESC,
               m.name ASC,
               m.merchant_id ASC
      """, countQuery = "SELECT COUNT(*) FROM merchants", nativeQuery = true)
  Page<MerchantEntity> findAllForStorefront(Pageable pageable);

  @Query(value = """
      SELECT m.*
        FROM merchants m
       WHERE (CAST(:searchPattern AS text) IS NULL OR LOWER(m.name) LIKE CAST(:searchPattern AS text))
         AND (CAST(:provinceCode AS text) IS NULL OR m.province_code = CAST(:provinceCode AS text))
       ORDER BY (
                 SELECT COALESCE(SUM(psc.sold_count), 0)
                   FROM products p
                   JOIN product_sold_counters psc ON psc.product_id = p.product_id
                  WHERE p.merchant_id = m.merchant_id
               ) DESC,
               (
                 SELECT COUNT(*)
                   FROM merchant_followers f
                  WHERE f.merchant_id = m.merchant_id
               ) DESC,
               m.name ASC,
               m.merchant_id ASC
      """, countQuery = """
      SELECT COUNT(*)
        FROM merchants m
       WHERE (CAST(:searchPattern AS text) IS NULL OR LOWER(m.name) LIKE CAST(:searchPattern AS text))
         AND (CAST(:provinceCode AS text) IS NULL OR m.province_code = CAST(:provinceCode AS text))
      """, nativeQuery = true)
  Page<MerchantEntity> searchStorefront(
      String searchPattern,
      String provinceCode,
      Pageable pageable);
}
