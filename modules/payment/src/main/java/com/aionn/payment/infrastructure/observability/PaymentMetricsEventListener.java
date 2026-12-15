package com.aionn.payment.infrastructure.observability;

import com.aionn.payment.application.port.out.observability.PaymentMetricsPort;
import com.aionn.payment.domain.event.PaymentEvents;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PaymentMetricsEventListener {

    private final PaymentMetricsPort metrics;

    @EventListener
    public void onPaymentInitiated(PaymentEvents.PaymentInitiated event) {
        metrics.paymentLifecycle("initiated");
    }

    @EventListener
    public void onPaymentProcessed(PaymentEvents.PaymentProcessed event) {
        metrics.paymentLifecycle("paid");
    }

    @EventListener
    public void onPaymentFailed(PaymentEvents.PaymentFailed event) {
        metrics.paymentLifecycle("failed");
    }

    @EventListener
    public void onPaymentRefunded(PaymentEvents.PaymentRefunded event) {
        metrics.paymentLifecycle("refunded");
    }
}
