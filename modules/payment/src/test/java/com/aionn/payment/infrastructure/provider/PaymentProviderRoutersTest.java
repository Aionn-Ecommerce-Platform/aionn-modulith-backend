package com.aionn.payment.infrastructure.provider;

import java.math.BigDecimal;
import java.time.Duration;

import com.aionn.payment.application.port.out.PaymentProviderClient;
import com.aionn.payment.application.port.out.observability.PaymentMetricsPort;
import com.aionn.payment.domain.exception.PaymentException;
import com.aionn.payment.domain.valueobject.PaymentGatewayKind;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentProviderRoutersTest {

    @Mock
    private PaymentProviderClient stripeClient;
    @Mock
    private PaymentMetricsPort metrics;

    private DefaultPaymentProviderRouter defaultRouter;
    private ResilientPaymentProviderRouter resilientRouter;

    @BeforeEach
    void setUp() {
        when(stripeClient.kind()).thenReturn(PaymentGatewayKind.STRIPE);
        defaultRouter = new DefaultPaymentProviderRouter(List.of(stripeClient));
        defaultRouter.buildIndex();

        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();

        resilientRouter = new ResilientPaymentProviderRouter(defaultRouter, retryRegistry, cbRegistry, metrics);
    }

    @Test
    void defaultRouterShouldRouteToConfiguredClient() {
        PaymentProviderClient client = defaultRouter.route(PaymentGatewayKind.STRIPE);
        assertNotNull(client);
        assertEquals(PaymentGatewayKind.STRIPE, client.kind());

        assertThrows(PaymentException.class, () -> defaultRouter.route(PaymentGatewayKind.VNPAY));
    }

    @Test
    void resilientRouterShouldWrapDefaultClient() {
        PaymentProviderClient client = resilientRouter.route(PaymentGatewayKind.STRIPE);
        assertNotNull(client);
        assertTrue(client instanceof ResilientPaymentProviderClient);
    }

    @Test
    void resilientClientShouldDelegateKind() {
        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();
        ResilientPaymentProviderClient resilient = new ResilientPaymentProviderClient(
                stripeClient, retryRegistry, cbRegistry, metrics);

        assertEquals(PaymentGatewayKind.STRIPE, resilient.kind());
    }

    @Test
    void resilientClientShouldDelegateAuthorize() {
        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();
        ResilientPaymentProviderClient resilient = new ResilientPaymentProviderClient(
                stripeClient, retryRegistry, cbRegistry, metrics);

        PaymentProviderClient.AuthorizationRequest req = new PaymentProviderClient.AuthorizationRequest(
                "pay-1", "order-1", "user-1", null, null,
                BigDecimal.TEN, "USD", "key-1", null);
        PaymentProviderClient.Authorization expected = new PaymentProviderClient.Authorization(
                true, "pi_123", null, null, null);
        when(stripeClient.authorize(req)).thenReturn(expected);

        PaymentProviderClient.Authorization result = resilient.authorize(req);

        assertEquals(expected, result);
        verify(metrics).providerOutcome("stripe", "authorize", "success");
    }

    @Test
    void resilientClientShouldRecordFailureMetricOnAuthorizeException() {
        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();
        ResilientPaymentProviderClient resilient = new ResilientPaymentProviderClient(
                stripeClient, retryRegistry, cbRegistry, metrics);

        PaymentProviderClient.AuthorizationRequest req = new PaymentProviderClient.AuthorizationRequest(
                "pay-1", "order-1", "user-1", null, null,
                BigDecimal.TEN, "USD", "key-1", null);
        when(stripeClient.authorize(req)).thenThrow(new RuntimeException("network error"));

        assertThrows(RuntimeException.class, () -> resilient.authorize(req));
        verify(metrics, atLeastOnce()).providerOutcome("stripe", "authorize", "failure");
    }

    @Test
    void resilientClientShouldDelegateRefund() {
        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();
        ResilientPaymentProviderClient resilient = new ResilientPaymentProviderClient(
                stripeClient, retryRegistry, cbRegistry, metrics);

        PaymentProviderClient.RefundRequest req = new PaymentProviderClient.RefundRequest(
                "pay-1", "pi_123", BigDecimal.TEN, "USD", "test reason", "refund-key");
        PaymentProviderClient.Refund expected = new PaymentProviderClient.Refund(true, "re_1", null);
        when(stripeClient.refund(req)).thenReturn(expected);

        PaymentProviderClient.Refund result = resilient.refund(req);

        assertEquals(expected, result);
        verify(metrics).providerOutcome("stripe", "refund", "success");
    }

    @Test
    void resilientClientShouldNotRetryRefundFailures() {
        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();
        ResilientPaymentProviderClient resilient = new ResilientPaymentProviderClient(
                stripeClient, retryRegistry, cbRegistry, metrics);
        PaymentProviderClient.RefundRequest req = new PaymentProviderClient.RefundRequest(
                "pay-1", "pi_123", BigDecimal.TEN, "USD", "test reason", "refund-key");
        when(stripeClient.refund(req)).thenThrow(new RuntimeException("response lost"));

        assertThrows(RuntimeException.class, () -> resilient.refund(req));

        verify(stripeClient, times(1)).refund(req);
        assertTrue(retryRegistry.getAllRetries().isEmpty());
    }

    @Test
    void resilientClientShouldIsolateCircuitBreakersByOperation() {
        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();
        ResilientPaymentProviderClient resilient = new ResilientPaymentProviderClient(
                stripeClient, retryRegistry, cbRegistry, metrics);
        PaymentProviderClient.AuthorizationRequest authorizationRequest = new PaymentProviderClient.AuthorizationRequest(
                "pay-1", "order-1", "user-1", null, null,
                BigDecimal.TEN, "USD", "key-1", null);
        PaymentProviderClient.RefundRequest refundRequest = new PaymentProviderClient.RefundRequest(
                "pay-1", "pi_123", BigDecimal.TEN, "USD", "test reason", "refund-key");
        when(stripeClient.authorize(authorizationRequest)).thenReturn(
                new PaymentProviderClient.Authorization(true, "pi_123", null, null, null));
        when(stripeClient.refund(refundRequest)).thenReturn(
                new PaymentProviderClient.Refund(true, "re_1", null));

        resilient.authorize(authorizationRequest);
        resilient.refund(refundRequest);

        assertNotNull(cbRegistry.find("payment-provider-stripe-authorize").orElse(null));
        assertNotNull(cbRegistry.find("payment-provider-stripe-refund").orElse(null));
    }

    @Test
    void resilientClientShouldDelegateVerifyAndParse() {
        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();
        ResilientPaymentProviderClient resilient = new ResilientPaymentProviderClient(
                stripeClient, retryRegistry, cbRegistry, metrics);

        PaymentProviderClient.WebhookEvent expected = new PaymentProviderClient.WebhookEvent(
                "stripe.payment_intent.succeeded", "pay-1", "pi_1",
                BigDecimal.TEN, "USD", true, null, null);
        when(stripeClient.verifyAndParse("body", "sig")).thenReturn(expected);

        PaymentProviderClient.WebhookEvent result = resilient.verifyAndParse("body", "sig");

        assertEquals(expected, result);
        verify(metrics).providerOutcome("stripe", "verifyWebhook", "success");
    }

    @Test
    void resilientClientShouldDelegateCancel() {
        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();
        ResilientPaymentProviderClient resilient = new ResilientPaymentProviderClient(
                stripeClient, retryRegistry, cbRegistry, metrics);
        when(stripeClient.cancel("pi_123")).thenReturn(true);

        boolean cancelled = resilient.cancel("pi_123");

        assertTrue(cancelled);
        verify(metrics).providerOutcome("stripe", "cancel", "success");
    }

    @Test
    void resilientClientShouldDelegateTimeoutCapabilities() {
        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();
        ResilientPaymentProviderClient resilient = new ResilientPaymentProviderClient(
                stripeClient, retryRegistry, cbRegistry, metrics);
        Duration window = Duration.ofMinutes(20);
        when(stripeClient.supportsTimeout()).thenReturn(true);
        when(stripeClient.localExpiryWindow()).thenReturn(window);

        assertTrue(resilient.supportsTimeout());
        assertEquals(window, resilient.localExpiryWindow());
    }

    @Test
    void resilientClientShouldDelegateGenerateInvoice() {
        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();
        ResilientPaymentProviderClient resilient = new ResilientPaymentProviderClient(
                stripeClient, retryRegistry, cbRegistry, metrics);

        when(stripeClient.generateInvoice("pay-1", "order-1", BigDecimal.TEN, "USD"))
                .thenReturn("https://invoice.url");

        String result = resilient.generateInvoice("pay-1", "order-1", BigDecimal.TEN, "USD");

        assertEquals("https://invoice.url", result);
        verify(metrics).providerOutcome("stripe", "generateInvoice", "success");
    }
}
