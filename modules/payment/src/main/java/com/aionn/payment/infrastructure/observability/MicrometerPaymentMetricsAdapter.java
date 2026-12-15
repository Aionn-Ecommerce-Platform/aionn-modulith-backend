package com.aionn.payment.infrastructure.observability;

import com.aionn.payment.application.port.out.observability.PaymentMetricsPort;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class MicrometerPaymentMetricsAdapter implements PaymentMetricsPort {

    private static final String GATEWAY_TAG = "gateway";

    private final MeterRegistry registry;

    public MicrometerPaymentMetricsAdapter(MeterRegistry registry) {
        this.registry = registry;
        // Register a zero baseline so the first isolated timeout error is
        // observable as an increase by Prometheus instead of starting at one.
        Counter.builder("payment.timeout.outcome")
                .tags(GATEWAY_TAG, "unknown", "outcome", "error")
                .register(registry);
    }

    @Override
    public void paymentLifecycle(String transition) {
        registry.counter("payment.lifecycle", "transition", transition).increment();
    }

    @Override
    public void methodLifecycle(String transition) {
        registry.counter("payment.method.lifecycle", "transition", transition).increment();
    }

    @Override
    public void ledgerEntry(String type) {
        registry.counter("payment.ledger.entry", "type", type).increment();
    }

    @Override
    public void providerOutcome(String gateway, String operation, String outcome) {
        registry.counter("payment.provider.outcome",
                GATEWAY_TAG, gateway, "operation", operation, "outcome", outcome).increment();
    }

    @Override
    public void reconciliation(String gateway, int matched, int mismatched) {
        registry.counter("payment.reconciliation.matched", GATEWAY_TAG, gateway).increment(matched);
        registry.counter("payment.reconciliation.mismatched", GATEWAY_TAG, gateway).increment(mismatched);
    }

    @Override
    public void settlementReconciliation(long matched, long mismatched) {
        registry.counter("payment.settlement.reconciliation", "result", "matched").increment(matched);
        registry.counter("payment.settlement.reconciliation", "result", "mismatched").increment(mismatched);
    }

    @Override
    public void timeoutOutcome(String gateway, String outcome) {
        registry.counter("payment.timeout.outcome",
                GATEWAY_TAG, gateway, "outcome", outcome).increment();
    }
}
