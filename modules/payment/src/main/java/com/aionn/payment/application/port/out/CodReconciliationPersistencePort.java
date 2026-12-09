package com.aionn.payment.application.port.out;

import com.aionn.payment.domain.model.CodReconciliation;

import java.util.List;
import java.util.Optional;

public interface CodReconciliationPersistencePort {

    CodReconciliation save(CodReconciliation reconciliation);

    Optional<CodReconciliation> findById(String codId);

    Optional<CodReconciliation> findByOrderId(String orderId);

    List<CodReconciliation> findByStatus(String status);

    List<CodReconciliation> findAll();

    List<CodReconciliation> findByStatus(String status, int page, int size);

    List<CodReconciliation> findAll(int page, int size);

    long countByStatus(String status);

    long countAll();

    List<CodReconciliation> search(String status, String search, int page, int size);

    long countSearch(String status, String search);
}
