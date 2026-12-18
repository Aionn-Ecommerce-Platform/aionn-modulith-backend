package com.aionn.payment.infrastructure.integration;

import com.aionn.contracts.port.payment.PaymentInitiatePort;
import com.aionn.payment.application.dto.payment.PaymentInitiation;
import com.aionn.payment.application.dto.payment.command.InitiatePaymentCommand;
import com.aionn.payment.application.service.PaymentService;
import com.aionn.payment.application.service.SettlementService;
import com.aionn.payment.domain.exception.PaymentException;
import com.aionn.payment.domain.model.Payment;
import com.aionn.payment.domain.valueobject.PaymentGatewayKind;
import com.aionn.payment.infrastructure.integration.listener.SettlementEventListener;
import com.aionn.payment.infrastructure.integration.ordering.PaymentInitiateAdapter;
import com.aionn.contracts.event.ordering.OrderApprovedIntegrationEvent;
import com.aionn.contracts.event.ordering.OrderCompletedIntegrationEvent;
import com.aionn.sharedkernel.domain.vo.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentIntegrationAdaptersTest {

    @Mock
    private SettlementService settlementService;
    @Mock
    private PaymentService paymentService;

    private SettlementEventListener listener;

    @BeforeEach
    void setUp() {
        listener = new SettlementEventListener(settlementService);
    }

    @Test
    void shouldHandleSettlementEvents() {
        OrderApprovedIntegrationEvent approvedEvent = new OrderApprovedIntegrationEvent(
                "evt-1", "order-1", "pay-1", Instant.now());

        OrderCompletedIntegrationEvent completedEvent = new OrderCompletedIntegrationEvent(
                "evt-2", "order-1", Instant.now());

        assertDoesNotThrow(() -> {
            listener.on(approvedEvent);
            listener.on(completedEvent);
        });

        verify(settlementService).onOrderApproved("order-1", "pay-1");
        verify(settlementService).onOrderCompleted("order-1");
    }

    @Test
    void paymentInitiateAdapterDelegatesCancelPendingForOrder() {
        when(paymentService.cancelPendingForOrder("order-1", "PAYMENT_TIMEOUT", "Payment timeout"))
                .thenReturn(1);
        PaymentInitiateAdapter adapter = new PaymentInitiateAdapter(paymentService);

        int result = adapter.cancelPendingForOrder("order-1", "PAYMENT_TIMEOUT", "Payment timeout");

        org.junit.jupiter.api.Assertions.assertEquals(1, result);
        verify(paymentService).cancelPendingForOrder("order-1", "PAYMENT_TIMEOUT", "Payment timeout");
    }

    @Test
    void paymentInitiateAdapterDelegatesRedirectPaymentToVnpayInitiation() {
        Payment payment = Payment.initiate("pay-vn-1", "order-1", "user-1", null,
                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.VNPAY, "idem-1", Instant.now());
        String returnUrl = "https://api.tuantranpro.id.vn/api/v1/payments/vnpay/return";
        when(paymentService.initiate(new InitiatePaymentCommand("order-1", "user-1", null,
                PaymentGatewayKind.VNPAY, "idem-1", null, null, null, returnUrl)))
                .thenReturn(new PaymentInitiation(payment, "https://sandbox.vnpayment.vn/pay"));
        PaymentInitiateAdapter adapter = new PaymentInitiateAdapter(paymentService);

        PaymentInitiatePort.TokenInitResult result = adapter.initRedirectPayment(
                "order-1", "user-1", "vnpay", "idem-1", returnUrl);

        assertEquals("pay-vn-1", result.paymentId());
        assertEquals("INITIATED", result.status());
        assertFalse(result.captured());
        assertEquals("https://sandbox.vnpayment.vn/pay", result.redirectUrl());
        verify(paymentService).initiate(new InitiatePaymentCommand("order-1", "user-1", null,
                PaymentGatewayKind.VNPAY, "idem-1", null, null, null, returnUrl));
    }

    @Test
    void paymentInitiateAdapterRejectsRedirectPaymentForNonVnpayGateway() {
        PaymentInitiateAdapter adapter = new PaymentInitiateAdapter(paymentService);

        assertThrows(PaymentException.class,
                () -> adapter.initRedirectPayment("order-1", "user-1", "STRIPE", "idem-1", null));
        verifyNoInteractions(paymentService);
    }

    @Test
    void paymentInitiateAdapterDelegatesSavedMethodPayment() {
        Payment payment = Payment.initiate("pay-saved-1", "order-1", "user-1", "method-1",
                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE, "idem-saved", Instant.now());
        String returnUrl = "https://api.tuantranpro.id.vn/api/v1/payments/stripe/return";
        when(paymentService.initiate(new InitiatePaymentCommand("order-1", "user-1", "method-1",
                PaymentGatewayKind.STRIPE, "idem-saved", null, null, null, returnUrl)))
                .thenReturn(new PaymentInitiation(payment, "https://stripe.test/3ds"));
        PaymentInitiateAdapter adapter = new PaymentInitiateAdapter(paymentService);

        PaymentInitiatePort.TokenInitResult result = adapter.initPaymentWithSavedMethod(
                "order-1", "user-1", "method-1", "STRIPE", "idem-saved", returnUrl);

        assertEquals("pay-saved-1", result.paymentId());
        assertEquals("INITIATED", result.status());
        assertFalse(result.captured());
        assertEquals("https://stripe.test/3ds", result.redirectUrl());
        verify(paymentService).initiate(new InitiatePaymentCommand("order-1", "user-1", "method-1",
                PaymentGatewayKind.STRIPE, "idem-saved", null, null, null, returnUrl));
    }

    @Test
    void paymentInitiateAdapterRejectsSavedMethodForNonStripeGateway() {
        PaymentInitiateAdapter adapter = new PaymentInitiateAdapter(paymentService);

        assertThrows(PaymentException.class,
                () -> adapter.initPaymentWithSavedMethod("order-1", "user-1", "method-1",
                        "VNPAY", "idem-saved", null));
        verifyNoInteractions(paymentService);
    }

    @Test
    void paymentInitiateAdapterRejectsBlankSavedMethodId() {
        PaymentInitiateAdapter adapter = new PaymentInitiateAdapter(paymentService);

        assertThrows(PaymentException.class,
                () -> adapter.initPaymentWithSavedMethod("order-1", "user-1", " ",
                        "STRIPE", "idem-saved", null));
        verifyNoInteractions(paymentService);
    }
}
