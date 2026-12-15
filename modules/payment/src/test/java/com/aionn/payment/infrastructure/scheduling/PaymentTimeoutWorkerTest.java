package com.aionn.payment.infrastructure.scheduling;

import com.aionn.payment.application.port.out.observability.PaymentMetricsPort;
import com.aionn.payment.application.service.PaymentService;
import com.aionn.payment.domain.model.Payment;
import com.aionn.payment.domain.valueobject.PaymentGatewayKind;
import com.aionn.payment.domain.valueobject.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentTimeoutWorkerTest {

    @Mock
    private PaymentService paymentService;
    @Mock
    private PaymentMetricsPort metrics;

    private PaymentTimeoutWorker worker;

    @BeforeEach
    void setUp() {
        worker = new PaymentTimeoutWorker(paymentService, metrics);
    }

    @Test
    void expireOneReturnsTrueWhenPaymentTimesOut() {
        Payment payment = mock(Payment.class);
        when(payment.getGateway()).thenReturn(PaymentGatewayKind.STRIPE);
        when(payment.getStatus()).thenReturn(PaymentStatus.FAILED);
        when(payment.getErrorCode()).thenReturn("PAYMENT_TIMEOUT");
        when(paymentService.expirePendingPayment("p-1")).thenReturn(payment);

        assertThat(worker.expireOne("p-1")).isTrue();
        verify(metrics).timeoutOutcome("stripe", "expired");
    }

    @Test
    void expireOneReturnsFalseWhenPaymentIsStillPending() {
        Payment payment = mock(Payment.class);
        when(payment.getGateway()).thenReturn(PaymentGatewayKind.VNPAY);
        when(payment.getStatus()).thenReturn(PaymentStatus.INITIATED);
        when(paymentService.expirePendingPayment("p-2")).thenReturn(payment);

        assertThat(worker.expireOne("p-2")).isFalse();
        verify(metrics).timeoutOutcome("vnpay", "pending");
    }

    @Test
    void expireOneReportsTerminalProviderFailureAsFailed() {
        Payment payment = mock(Payment.class);
        when(payment.getGateway()).thenReturn(PaymentGatewayKind.STRIPE);
        when(payment.getStatus()).thenReturn(PaymentStatus.FAILED);
        when(payment.getErrorCode()).thenReturn("STRIPE_PAYMENT_FAILED");
        when(paymentService.expirePendingPayment("p-4")).thenReturn(payment);

        assertThat(worker.expireOne("p-4")).isFalse();
        verify(metrics).timeoutOutcome("stripe", "failed");
    }

    @Test
    void expireOneRecordsErrorMetricAndPropagates() {
        doThrow(new RuntimeException("provider down"))
                .when(paymentService).expirePendingPayment("p-3");

        assertThatThrownBy(() -> worker.expireOne("p-3"))
                .isInstanceOf(RuntimeException.class);
        verify(metrics).timeoutOutcome("unknown", "error");
    }
}
