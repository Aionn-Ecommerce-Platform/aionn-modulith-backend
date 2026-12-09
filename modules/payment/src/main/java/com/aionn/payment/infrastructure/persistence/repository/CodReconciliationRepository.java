package com.aionn.payment.infrastructure.persistence.repository;

import com.aionn.payment.infrastructure.persistence.entity.CodReconciliationEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CodReconciliationRepository extends JpaRepository<CodReconciliationEntity, String> {

    Optional<CodReconciliationEntity> findByOrderId(String orderId);

    List<CodReconciliationEntity> findByStatusOrderByCreatedAtAsc(String status);

    List<CodReconciliationEntity> findByStatusOrderByCreatedAtAsc(String status, Pageable pageable);

    List<CodReconciliationEntity> findAllByOrderByCreatedAtDesc();

    List<CodReconciliationEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);

    long countByStatus(String status);

    @Query("""
            SELECT c FROM CodReconciliationEntity c
            WHERE (:status = '' OR c.status = :status)
              AND (:search = ''
                OR LOWER(c.orderId) LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(c.merchantId) LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(c.trackingCode) LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(c.remittanceRef) LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(c.note) LIKE LOWER(CONCAT('%', :search, '%')))
            ORDER BY c.createdAt DESC
            """)
    List<CodReconciliationEntity> search(@Param("status") String status,
            @Param("search") String search, Pageable pageable);

    @Query("""
            SELECT COUNT(c) FROM CodReconciliationEntity c
            WHERE (:status = '' OR c.status = :status)
              AND (:search = ''
                OR LOWER(c.orderId) LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(c.merchantId) LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(c.trackingCode) LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(c.remittanceRef) LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(c.note) LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    long countSearch(@Param("status") String status, @Param("search") String search);
}
