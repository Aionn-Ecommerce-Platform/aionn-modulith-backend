package com.aionn.payment.infrastructure.persistence.repository;

import com.aionn.payment.infrastructure.persistence.entity.CodReconciliationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CodReconciliationRepository extends JpaRepository<CodReconciliationEntity, String> {

    Optional<CodReconciliationEntity> findByOrderId(String orderId);

    List<CodReconciliationEntity> findByStatusOrderByCreatedAtAsc(String status);

    List<CodReconciliationEntity> findAllByOrderByCreatedAtDesc();
}
