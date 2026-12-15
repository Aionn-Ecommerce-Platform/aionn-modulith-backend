package com.aionn.payment.infrastructure.persistence.adapter.payment;

import java.util.List;

import com.aionn.payment.application.port.out.PaymentPersistencePort;
import com.aionn.payment.domain.model.Payment;
import com.aionn.payment.infrastructure.persistence.entity.PaymentEntity;
import com.aionn.payment.infrastructure.persistence.mapper.PaymentDomainMapper;
import com.aionn.payment.infrastructure.persistence.repository.PaymentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import com.aionn.payment.domain.valueobject.PaymentGatewayKind;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentPersistenceAdapterTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private PaymentDomainMapper paymentDomainMapper;

    @InjectMocks
    private PaymentPersistenceAdapter adapter;

    @Test
    void shouldFindById() {
        PaymentEntity entity = new PaymentEntity();
        Payment domain = mock(Payment.class);

        when(paymentRepository.findById("pay-1")).thenReturn(Optional.of(entity));
        when(paymentDomainMapper.toDomain(entity)).thenReturn(domain);

        Optional<Payment> result = adapter.findById("pay-1");

        assertTrue(result.isPresent());
        assertEquals(domain, result.get());
    }

    @Test
    void shouldFindByIdempty() {
        when(paymentRepository.findById("pay-2")).thenReturn(Optional.empty());

        Optional<Payment> result = adapter.findById("pay-2");

        assertFalse(result.isPresent());
    }

    @Test
    void shouldSavePayment() {
        Payment domain = mock(Payment.class);
        PaymentEntity entity = new PaymentEntity();

        when(paymentDomainMapper.toEntity(domain, null)).thenReturn(entity);
        when(paymentRepository.saveAndFlush(entity)).thenReturn(entity);
        when(paymentDomainMapper.toDomain(entity)).thenReturn(domain);

        Payment result = adapter.save(domain);

        assertEquals(domain, result);
        verify(paymentRepository).saveAndFlush(entity);
    }

    @Test
    void shouldFindByIdempotencyKey() {
        PaymentEntity entity = new PaymentEntity();
        Payment domain = mock(Payment.class);

        when(paymentRepository.findByIdempotencyKey("idem-1")).thenReturn(Optional.of(entity));
        when(paymentDomainMapper.toDomain(entity)).thenReturn(domain);

        Optional<Payment> result = adapter.findByIdempotencyKey("idem-1");

        assertTrue(result.isPresent());
        assertEquals(domain, result.get());
    }

    @Test
    void shouldFindByOrderId() {
        PaymentEntity entity = new PaymentEntity();
        Payment domain = mock(Payment.class);

        when(paymentRepository.findByOrderId("order-1")).thenReturn(List.of(entity));
        when(paymentDomainMapper.toDomain(entity)).thenReturn(domain);

        List<Payment> results = adapter.findByOrderId("order-1");

        assertEquals(1, results.size());
        assertEquals(domain, results.get(0));
    }

    @Test
    void shouldFindExpirablePendingForTimeoutGateways() {
        Instant cutoff = Instant.parse("2026-01-01T00:00:00Z");
        Instant createdAt = Instant.parse("2025-12-31T23:50:00Z");
        when(paymentRepository.findExpirablePendingFirst(eq(cutoff), eq(List.of("STRIPE")), any()))
                .thenReturn(List.<Object[]>of(new Object[] {"p-1", createdAt}));

        List<PaymentPersistencePort.ExpirablePayment> results = adapter.findExpirablePending(
                cutoff, List.of(PaymentGatewayKind.STRIPE), null, null, 20);

        assertEquals(List.of(new PaymentPersistencePort.ExpirablePayment("p-1", createdAt)), results);
    }

    @Test
    void shouldUseCursorQueryWhenContinuingAfterAPayment() {
        Instant cutoff = Instant.parse("2026-01-01T00:00:00Z");
        Instant after = Instant.parse("2025-12-31T23:50:00Z");
        Instant createdAt = Instant.parse("2025-12-31T23:51:00Z");
        when(paymentRepository.findExpirablePendingAfter(
                eq(cutoff), eq(List.of("STRIPE")), eq(after), eq("p-1"), any()))
                .thenReturn(List.<Object[]>of(new Object[] {"p-2", createdAt}));

        List<PaymentPersistencePort.ExpirablePayment> results = adapter.findExpirablePending(
                cutoff, List.of(PaymentGatewayKind.STRIPE), after, "p-1", 20);

        assertEquals(List.of(new PaymentPersistencePort.ExpirablePayment("p-2", createdAt)), results);
    }

    @Test
    void shouldUseSentinelWhenNoGatewaySupportsTimeout() {
        Instant cutoff = Instant.parse("2026-01-01T00:00:00Z");
        Instant createdAt = Instant.parse("2025-12-31T23:50:00Z");
        when(paymentRepository.findExpirablePendingFirst(eq(cutoff), eq(List.of("")), any()))
                .thenReturn(List.<Object[]>of(new Object[] {"p-no-txn", createdAt}));

        List<PaymentPersistencePort.ExpirablePayment> results = adapter.findExpirablePending(
                cutoff, List.of(), null, null, 10);

        assertEquals(List.of(new PaymentPersistencePort.ExpirablePayment("p-no-txn", createdAt)), results);
    }
}
