package com.aionn.payment.infrastructure.scheduling;

import com.aionn.payment.application.port.out.PaymentPersistencePort;
import com.aionn.payment.application.port.out.PaymentPersistencePort.ExpirablePayment;
import com.aionn.payment.application.port.out.PaymentProviderRouter;
import com.aionn.payment.application.port.out.observability.PaymentMetricsPort;
import com.aionn.payment.domain.valueobject.PaymentGatewayKind;
import com.aionn.payment.infrastructure.config.properties.PaymentTimeoutProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentTimeoutSchedulerTest {

    @Mock
    private PaymentPersistencePort paymentPersistencePort;
    @Mock
    private PaymentProviderRouter providerRouter;
    @Mock
    private PaymentTimeoutWorker worker;
    @Mock
    private PaymentMetricsPort metrics;

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private PaymentTimeoutScheduler scheduler(int timeoutMinutes, int batchSize) {
        return new PaymentTimeoutScheduler(
                paymentPersistencePort,
                providerRouter,
                worker,
                new PaymentTimeoutProperties(true, timeoutMinutes, 60000L, batchSize),
                CLOCK,
                metrics);
    }

    private static ExpirablePayment expirable(String paymentId, Instant createdAt) {
        return new ExpirablePayment(paymentId, createdAt);
    }

    @Test
    void runExpiresStalePendingPayments() {
        Set<PaymentGatewayKind> gateways = Set.of(PaymentGatewayKind.STRIPE);
        Instant oldest = NOW.minusSeconds(1000);
        when(providerRouter.timeoutableGateways()).thenReturn(gateways);
        when(paymentPersistencePort.findExpirablePending(
                NOW.minusSeconds(900), gateways, null, null, 25))
                .thenReturn(List.of(expirable("p-1", oldest), expirable("p-2", oldest.plusSeconds(1))));
        when(worker.expireOne("p-1")).thenReturn(true);
        when(worker.expireOne("p-2")).thenReturn(false);

        scheduler(15, 25).run();

        verify(paymentPersistencePort).findExpirablePending(
                NOW.minusSeconds(900), gateways, null, null, 25);
        verify(worker).expireOne("p-1");
        verify(worker).expireOne("p-2");
    }

    @Test
    void runContinuesWhenOnePaymentFails() {
        Set<PaymentGatewayKind> gateways = Set.of(PaymentGatewayKind.STRIPE);
        when(providerRouter.timeoutableGateways()).thenReturn(gateways);
        when(paymentPersistencePort.findExpirablePending(
                any(Instant.class), anyCollection(), any(), any(), anyInt()))
                .thenReturn(List.of(
                        expirable("p-1", NOW.minusSeconds(1000)),
                        expirable("p-2", NOW.minusSeconds(999))));
        doThrow(new RuntimeException("provider unavailable")).when(worker).expireOne("p-1");

        scheduler(15, 10).run();

        verify(worker).expireOne("p-1");
        verify(worker).expireOne("p-2");
    }

    @Test
    void runAdvancesCursorPastAFullBatchAndWrapsAfterTheLastPage() {
        Set<PaymentGatewayKind> gateways = Set.of(PaymentGatewayKind.STRIPE);
        Instant first = NOW.minusSeconds(1000);
        Instant second = NOW.minusSeconds(900);
        when(providerRouter.timeoutableGateways()).thenReturn(gateways);
        when(paymentPersistencePort.findExpirablePending(
                NOW.minusSeconds(900), gateways, null, null, 1))
                .thenReturn(List.of(expirable("p-1", first)));
        when(paymentPersistencePort.findExpirablePending(
                NOW.minusSeconds(900), gateways, first, "p-1", 1))
                .thenReturn(List.of(expirable("p-2", second)));
        when(paymentPersistencePort.findExpirablePending(
                NOW.minusSeconds(900), gateways, second, "p-2", 1))
                .thenReturn(List.of());
        PaymentTimeoutScheduler scheduler = scheduler(15, 1);

        scheduler.run();
        scheduler.run();
        scheduler.run();
        scheduler.run();

        verify(paymentPersistencePort, org.mockito.Mockito.times(2)).findExpirablePending(
                NOW.minusSeconds(900), gateways, null, null, 1);
        verify(paymentPersistencePort).findExpirablePending(
                NOW.minusSeconds(900), gateways, first, "p-1", 1);
        verify(paymentPersistencePort).findExpirablePending(
                NOW.minusSeconds(900), gateways, second, "p-2", 1);
    }

    @Test
    void runHandlesRepositoryFailureGracefullyAndRecordsErrorMetric() {
        when(providerRouter.timeoutableGateways()).thenReturn(Set.of(PaymentGatewayKind.STRIPE));
        when(paymentPersistencePort.findExpirablePending(
                any(Instant.class), anyCollection(), any(), any(), anyInt()))
                .thenThrow(new RuntimeException("database unavailable"));

        scheduler(15, 10).run();

        verify(worker, never()).expireOne(any());
        verify(metrics).timeoutOutcome("unknown", "error");
    }
}
