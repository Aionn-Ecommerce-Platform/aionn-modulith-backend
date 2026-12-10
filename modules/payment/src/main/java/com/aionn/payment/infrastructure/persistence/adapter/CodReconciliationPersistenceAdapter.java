package com.aionn.payment.infrastructure.persistence.adapter;

import com.aionn.payment.application.port.out.CodReconciliationPersistencePort;
import com.aionn.payment.domain.model.CodReconciliation;
import com.aionn.payment.infrastructure.persistence.entity.CodReconciliationEntity;
import com.aionn.payment.infrastructure.persistence.mapper.CodReconciliationDomainMapper;
import com.aionn.payment.infrastructure.persistence.repository.CodReconciliationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class CodReconciliationPersistenceAdapter implements CodReconciliationPersistencePort {

    private final CodReconciliationRepository jpa;
    private final CodReconciliationDomainMapper mapper;

    @Override
    public CodReconciliation save(CodReconciliation reconciliation) {
        CodReconciliationEntity existing = jpa.findById(reconciliation.getCodId()).orElse(null);
        return mapper.toDomain(jpa.save(mapper.toEntity(reconciliation, existing)));
    }

    @Override
    public Optional<CodReconciliation> findById(String codId) {
        return jpa.findById(codId).map(mapper::toDomain);
    }

    @Override
    public Optional<CodReconciliation> findByOrderId(String orderId) {
        return jpa.findByOrderId(orderId).map(mapper::toDomain);
    }

    @Override
    public List<CodReconciliation> findByStatus(String status) {
        return jpa.findByStatusOrderByCreatedAtAsc(status).stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<CodReconciliation> findAll() {
        return jpa.findAllByOrderByCreatedAtDesc().stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<CodReconciliation> findByStatus(String status, int page, int size) {
        return jpa.findByStatusOrderByCreatedAtAsc(status,
                PageRequest.of(Math.max(0, page), Math.max(1, size))).stream()
                .map(mapper::toDomain).toList();
    }

    @Override
    public List<CodReconciliation> findAll(int page, int size) {
        return jpa.findAllByOrderByCreatedAtDesc(
                PageRequest.of(Math.max(0, page), Math.max(1, size))).stream()
                .map(mapper::toDomain).toList();
    }

    @Override
    public long countByStatus(String status) {
        return jpa.countByStatus(status);
    }

    @Override
    public long countAll() {
        return jpa.count();
    }

    @Override
    public List<CodReconciliation> search(String status, String search, int page, int size) {
        return jpa.search(status == null ? "" : status, search == null ? "" : search,
                PageRequest.of(Math.max(0, page), Math.max(1, size))).stream()
                .map(mapper::toDomain).toList();
    }

    @Override
    public long countSearch(String status, String search) {
        return jpa.countSearch(status == null ? "" : status, search == null ? "" : search);
    }
}
