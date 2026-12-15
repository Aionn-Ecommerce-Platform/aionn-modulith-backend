package com.aionn.payment.infrastructure.persistence.adapter.payment;

import com.aionn.payment.application.port.out.PaymentPersistencePort;
import com.aionn.payment.domain.model.Payment;
import com.aionn.payment.domain.valueobject.PaymentGatewayKind;
import com.aionn.payment.infrastructure.persistence.entity.PaymentEntity;
import com.aionn.payment.infrastructure.persistence.mapper.PaymentDomainMapper;
import com.aionn.payment.infrastructure.persistence.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class PaymentPersistenceAdapter implements PaymentPersistencePort {

    private final PaymentRepository jpa;
    private final PaymentDomainMapper mapper;

    @Override
    public Payment save(Payment payment) {
        PaymentEntity existing = jpa.findById(payment.getPaymentId()).orElse(null);
        // Flush eagerly so unique/locking violations (for example a concurrent
        // idempotency-key insert) surface at the call site and can be handled
        // inside the service rather than after the transaction commits.
        return mapper.toDomain(jpa.saveAndFlush(mapper.toEntity(payment, existing)));
    }

    @Override
    public Optional<Payment> findById(String paymentId) {
        return jpa.findById(paymentId).map(mapper::toDomain);
    }

    @Override
    public Optional<Payment> lockById(String paymentId) {
        return jpa.lockById(paymentId).map(mapper::toDomain);
    }

    @Override
    public Optional<Payment> findByIdempotencyKey(String idempotencyKey) {
        return jpa.findByIdempotencyKey(idempotencyKey).map(mapper::toDomain);
    }

    @Override
    public List<Payment> findByOrderId(String orderId) {
        return jpa.findByOrderId(orderId).stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<ExpirablePayment> findExpirablePending(Instant cutoff,
            Collection<PaymentGatewayKind> gateways, Instant afterCreatedAt,
            String afterPaymentId, int limit) {
        List<String> gatewayNames = gateways == null || gateways.isEmpty()
                ? List.of("")
                : gateways.stream().map(Enum::name).toList();
        PageRequest page = PageRequest.of(0, Math.max(1, limit));
        List<Object[]> rows = afterCreatedAt == null || afterPaymentId == null
                ? jpa.findExpirablePendingFirst(cutoff, gatewayNames, page)
                : jpa.findExpirablePendingAfter(cutoff, gatewayNames, afterCreatedAt,
                        afterPaymentId, page);
        return rows.stream()
                .map(row -> new ExpirablePayment((String) row[0], (Instant) row[1]))
                .toList();
    }

    @Override
    public List<Payment> searchAdmin(String status, String gateway, String search,
            Instant from, Instant to, int page, int size) {
        return jpa.searchAdmin(status, gateway, search, from, to,
                PageRequest.of(Math.max(0, page), Math.max(1, size))).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countAdmin(String status, String gateway, String search, Instant from, Instant to) {
        return jpa.countAdmin(status, gateway, search, from, to);
    }
}

