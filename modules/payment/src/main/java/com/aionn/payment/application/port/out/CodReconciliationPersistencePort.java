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
}
