package com.aionn.shipping.infrastructure.carrier;

import com.aionn.shipping.application.port.out.CarrierClient;
import com.aionn.shipping.application.port.out.observability.ShippingMetricsPort;
import com.aionn.shipping.domain.exception.ShippingErrorCode;
import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import com.aionn.shipping.domain.valueobject.ShipmentDimensions;
import com.aionn.sharedkernel.common.exception.DomainException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Supplier;

@Slf4j
@Component
@Primary
@Order(0)
public class ResilientCarrierClient implements CarrierClient {

    private static final String INSTANCE = "shipping-carrier";
    private static final String POLL_INSTANCE = "shipping-carrier-poll";

    private final CarrierClient delegate;
    private final Retry retry;
    private final CircuitBreaker circuitBreaker;
    private final CircuitBreaker pollCircuitBreaker;
    private final ShippingMetricsPort metrics;

    public ResilientCarrierClient(
            List<CarrierClient> delegates,
            RetryRegistry retryRegistry,
            CircuitBreakerRegistry circuitBreakerRegistry,
            ShippingMetricsPort metrics) {
        this.delegate = delegates.stream()
                .filter(impl -> !(impl instanceof ResilientCarrierClient))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "No underlying CarrierClient implementation found"));
        this.retry = retryRegistry.retry(INSTANCE);
        CircuitBreakerConfig breakerConfig = CircuitBreakerConfig
                .from(circuitBreakerRegistry.getDefaultConfig())
                .recordException(ResilientCarrierClient::shouldRecordFailure)
                .build();
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(INSTANCE, breakerConfig);
        // Status polling runs on a scheduler and can hit many stale/demo tracking
        // codes. Keep it on its own breaker so poll failures never block checkout
        // quotes or merchant-initiated carrier registration.
        this.pollCircuitBreaker = circuitBreakerRegistry.circuitBreaker(POLL_INSTANCE, breakerConfig);
        this.metrics = metrics;
    }

    /**
     * Carrier 4xx responses are payload/configuration problems, not provider
     * outages. Counting them would open the breaker on a single bad address and
     * block every later quote or registration.
     */
    private static boolean shouldRecordFailure(Throwable ex) {
        if (ex instanceof DomainException domainException) {
            return !ShippingErrorCode.SHIPMENT_CARRIER_REJECTED.getCode()
                    .equals(domainException.getErrorCode());
        }
        return true;
    }

    @Override
    public Quote quote(ShipmentAddress origin, ShipmentAddress address,
            ShipmentDimensions dimensions, String currency) {
        return execute("quote", () -> origin == null
                ? delegate.quote(address, dimensions, currency)
                : delegate.quote(origin, address, dimensions, currency));
    }

    @Override
    public Registration register(String shipmentId, String orderId, ShipmentAddress origin,
            ShipmentAddress address, ShipmentDimensions dimensions, BigDecimal codAmount,
            BigDecimal shippingFee, String currency) {
        return execute("register",
                () -> origin == null
                        ? delegate.register(shipmentId, orderId, address, dimensions,
                                codAmount, shippingFee, currency)
                        : delegate.register(shipmentId, orderId, origin, address, dimensions,
                                codAmount, shippingFee, currency));
    }

    @Override
    public Registration registerReturn(String pickupId, String returnId,
            ShipmentAddress customerAddress, ShipmentAddress warehouseAddress,
            ShipmentDimensions dimensions, String currency) {
        return execute("registerReturn", () -> delegate.registerReturn(
                pickupId, returnId, customerAddress, warehouseAddress, dimensions, currency));
    }

    @Override
    public String fetchLabel(String trackingCode) {
        return execute("fetchLabel", () -> delegate.fetchLabel(trackingCode));
    }

    @Override
    public void cancel(String trackingCode, String reason) {
        execute("cancel", () -> {
            delegate.cancel(trackingCode, reason);
            return null;
        });
    }

    @Override
    public CarrierClient.OrderDetail fetchOrderDetail(String trackingCode) {
        return executeWith(pollCircuitBreaker, "fetchOrderDetail",
                () -> delegate.fetchOrderDetail(trackingCode));
    }

    private <T> T execute(String operation, Supplier<T> action) {
        return executeWith(circuitBreaker, operation, action);
    }

    private <T> T executeWith(CircuitBreaker breaker, String operation, Supplier<T> action) {
        Supplier<T> decorated = Retry.decorateSupplier(retry,
                CircuitBreaker.decorateSupplier(breaker, action));
        try {
            T result = decorated.get();
            metrics.carrierOutcome(operation, "success");
            return result;
        } catch (RuntimeException ex) {
            metrics.carrierOutcome(operation, "failure");
            log.error("Carrier {} failed: {}", operation, ex.getMessage());
            throw ex;
        }
    }
}
