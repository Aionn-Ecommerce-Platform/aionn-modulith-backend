package com.aionn.payment.application.port.out;

import com.aionn.payment.domain.model.Payment;
import com.aionn.payment.domain.valueobject.PaymentGatewayKind;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentPersistencePort {

    Payment save(Payment payment);

    Optional<Payment> findById(String paymentId);

    Optional<Payment> lockById(String paymentId);

    Optional<Payment> findByIdempotencyKey(String idempotencyKey);

    List<Payment> findByOrderId(String orderId);

    List<String> findExpirablePendingIds(Instant cutoff, Collection<PaymentGatewayKind> gateways, int limit);

    List<Payment> searchAdmin(String status, String gateway, String search,
            Instant from, Instant to, int page, int size);

    long countAdmin(String status, String gateway, String search, Instant from, Instant to);
}

