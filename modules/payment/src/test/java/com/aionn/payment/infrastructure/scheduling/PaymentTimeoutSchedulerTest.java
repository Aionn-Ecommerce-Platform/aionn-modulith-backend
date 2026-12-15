package com.aionn.payment.infrastructure.scheduling;

import com.aionn.payment.application.port.out.PaymentPersistencePort;
import com.aionn.payment.application.port.out.PaymentProviderRouter;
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

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private PaymentTimeoutScheduler scheduler(int timeoutMinutes, int batchSize) {
        return new PaymentTimeoutScheduler(
                paymentPersistencePort,
                providerRouter,
                worker,
                new PaymentTimeoutProperties(true, timeoutMinutes, 60000L, batchSize),
                CLOCK);
    }

    @Test
    void runExpiresStalePendingPayments() {
        Set<PaymentGatewayKind> gateways = Set.of(PaymentGatewayKind.STRIPE);
        when(providerRouter.timeoutableGateways()).thenReturn(gateways);
        when(paymentPersistencePort.findExpirablePendingIds(NOW.minusSeconds(900), gateways, 25))
                .thenReturn(List.of("p-1", "p-2"));
        when(worker.expireOne("p-1")).thenReturn(true);
        when(worker.expireOne("p-2")).thenReturn(false);

        scheduler(15, 25).run();

        verify(paymentPersistencePort).findExpirablePendingIds(NOW.minusSeconds(900), gateways, 25);
        verify(worker).expireOne("p-1");
        verify(worker).expireOne("p-2");
    }

    @Test
    void runContinuesWhenOnePaymentFails() {
        Set<PaymentGatewayKind> gateways = Set.of(PaymentGatewayKind.STRIPE);
        when(providerRouter.timeoutableGateways()).thenReturn(gateways);
        when(paymentPersistencePort.findExpirablePendingIds(
                any(Instant.class), anyCollection(), anyInt()))
                .thenReturn(List.of("p-1", "p-2"));
        doThrow(new RuntimeException("provider unavailable")).when(worker).expireOne("p-1");

        scheduler(15, 10).run();

        verify(worker).expireOne("p-1");
        verify(worker).expireOne("p-2");
    }

    @Test
    void runHandlesRepositoryFailureGracefully() {
        when(providerRouter.timeoutableGateways()).thenReturn(Set.of(PaymentGatewayKind.STRIPE));
        when(paymentPersistencePort.findExpirablePendingIds(
                any(Instant.class), anyCollection(), anyInt()))
                .thenThrow(new RuntimeException("database unavailable"));

        scheduler(15, 10).run();

        verify(worker, never()).expireOne(any());
    }
}
