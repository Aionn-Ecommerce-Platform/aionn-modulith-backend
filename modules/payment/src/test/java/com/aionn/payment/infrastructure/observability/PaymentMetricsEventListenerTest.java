package com.aionn.payment.infrastructure.observability;

import com.aionn.payment.application.port.out.observability.PaymentMetricsPort;
import com.aionn.payment.domain.event.PaymentEvents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class PaymentMetricsEventListenerTest {

    @Mock
    private PaymentMetricsPort metrics;

    @Test
    void recordsPaymentLifecycleTransitions() {
        PaymentMetricsEventListener listener = new PaymentMetricsEventListener(metrics);
        Instant now = Instant.parse("2026-01-01T00:00:00Z");

        listener.onPaymentInitiated(new PaymentEvents.PaymentInitiated(
                "p-1", "o-1", BigDecimal.TEN, "VND", "STRIPE", null, "idem-1", now));
        listener.onPaymentProcessed(new PaymentEvents.PaymentProcessed(
                "p-1", "o-1", "txn-1", "STRIPE", BigDecimal.TEN, "VND", now, now));
        listener.onPaymentFailed(new PaymentEvents.PaymentFailed(
                "p-1", "o-1", "PAYMENT_TIMEOUT", "Timed out", now));
        listener.onPaymentRefunded(new PaymentEvents.PaymentRefunded(
                "p-1", "o-1", "refund-1", BigDecimal.TEN, "VND", "reason", now));

        verify(metrics).paymentLifecycle("initiated");
        verify(metrics).paymentLifecycle("paid");
        verify(metrics).paymentLifecycle("failed");
        verify(metrics).paymentLifecycle("refunded");
    }
}
