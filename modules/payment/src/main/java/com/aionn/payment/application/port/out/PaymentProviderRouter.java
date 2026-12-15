package com.aionn.payment.application.port.out;

import com.aionn.payment.domain.valueobject.PaymentGatewayKind;

import java.util.Set;

/** Picks the {@link PaymentProviderClient} for a given gateway kind. */
public interface PaymentProviderRouter {
    PaymentProviderClient route(PaymentGatewayKind kind);

    default Set<PaymentGatewayKind> cancellableGateways() {
        return Set.of();
    }

    default Set<PaymentGatewayKind> timeoutableGateways() {
        return Set.of();
    }
}
