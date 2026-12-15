package com.aionn.payment.infrastructure.persistence.repository;

import java.math.BigDecimal;

import com.aionn.payment.infrastructure.persistence.entity.PaymentEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.time.Instant;

public interface PaymentRepository extends JpaRepository<PaymentEntity, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select payment from PaymentEntity payment where payment.paymentId = :paymentId")
    Optional<PaymentEntity> lockById(@Param("paymentId") String paymentId);

    Optional<PaymentEntity> findByIdempotencyKey(String idempotencyKey);

    List<PaymentEntity> findByOrderId(String orderId);

    @Query("""
            SELECT p.paymentId, p.createdAt FROM PaymentEntity p
             WHERE p.status IN ('INITIATED', 'PROCESSING')
               AND p.createdAt <= :cutoff
               AND (p.transactionNo IS NULL OR p.transactionNo = '' OR p.gateway IN :gateways)
             ORDER BY p.createdAt ASC, p.paymentId ASC
            """)
    List<Object[]> findExpirablePendingFirst(@Param("cutoff") Instant cutoff,
            @Param("gateways") List<String> gateways, Pageable pageable);

    @Query("""
            SELECT p.paymentId, p.createdAt FROM PaymentEntity p
             WHERE p.status IN ('INITIATED', 'PROCESSING')
               AND p.createdAt <= :cutoff
               AND (p.transactionNo IS NULL OR p.transactionNo = '' OR p.gateway IN :gateways)
               AND (p.createdAt > :afterCreatedAt
                    OR (p.createdAt = :afterCreatedAt AND p.paymentId > :afterPaymentId))
             ORDER BY p.createdAt ASC, p.paymentId ASC
            """)
    List<Object[]> findExpirablePendingAfter(@Param("cutoff") Instant cutoff,
            @Param("gateways") List<String> gateways,
            @Param("afterCreatedAt") Instant afterCreatedAt,
            @Param("afterPaymentId") String afterPaymentId, Pageable pageable);

    @Query("""
            SELECT p FROM PaymentEntity p
             WHERE (:status = '' OR p.status = :status)
               AND (:gateway = '' OR p.gateway = :gateway)
               AND (:search = '' OR LOWER(p.paymentId) LIKE LOWER(CONCAT('%', :search, '%'))
                    OR LOWER(p.orderId) LIKE LOWER(CONCAT('%', :search, '%'))
                    OR LOWER(p.userId) LIKE LOWER(CONCAT('%', :search, '%'))
                    OR LOWER(COALESCE(p.transactionNo, '')) LIKE LOWER(CONCAT('%', :search, '%')))
               AND p.createdAt >= :from AND p.createdAt < :to
             ORDER BY p.createdAt DESC
            """)
    Page<PaymentEntity> searchAdmin(@Param("status") String status,
            @Param("gateway") String gateway,
            @Param("search") String search,
            @Param("from") Instant from,
            @Param("to") Instant to,
            Pageable pageable);

    @Query("""
            SELECT COUNT(p) FROM PaymentEntity p
             WHERE (:status = '' OR p.status = :status)
               AND (:gateway = '' OR p.gateway = :gateway)
               AND (:search = '' OR LOWER(p.paymentId) LIKE LOWER(CONCAT('%', :search, '%'))
                    OR LOWER(p.orderId) LIKE LOWER(CONCAT('%', :search, '%'))
                    OR LOWER(p.userId) LIKE LOWER(CONCAT('%', :search, '%'))
                    OR LOWER(COALESCE(p.transactionNo, '')) LIKE LOWER(CONCAT('%', :search, '%')))
               AND p.createdAt >= :from AND p.createdAt < :to
            """)
    long countAdmin(@Param("status") String status,
            @Param("gateway") String gateway,
            @Param("search") String search,
            @Param("from") Instant from,
            @Param("to") Instant to);

    @Query("SELECT COALESCE(SUM(p.refundedAmount), 0) AS refundAmount, "
            + "SUM(CASE WHEN p.refundedAmount > 0 THEN 1 ELSE 0 END) AS refundCount, "
            + "SUM(CASE WHEN p.status IN ('PAID', 'REFUNDED') THEN 1 ELSE 0 END) AS paidCount "
            + "FROM PaymentEntity p WHERE p.createdAt >= :from AND p.createdAt < :to AND p.currency = :currency")
    PaymentSummaryProjection summarize(@Param("from") Instant from, @Param("to") Instant to,
            @Param("currency") String currency);

    @Query("SELECT p.status AS status, COUNT(p) AS count FROM PaymentEntity p "
            + "WHERE p.createdAt >= :from AND p.createdAt < :to AND p.currency = :currency GROUP BY p.status")
    List<StatusCountProjection> countByStatus(@Param("from") Instant from, @Param("to") Instant to,
            @Param("currency") String currency);

    interface PaymentSummaryProjection {
        BigDecimal getRefundAmount();
        Long getRefundCount();
        Long getPaidCount();
    }

    interface StatusCountProjection {
        String getStatus();
        Long getCount();
    }
}

