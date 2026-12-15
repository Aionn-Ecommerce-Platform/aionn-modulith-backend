package com.aionn.payment.infrastructure.scheduling;

import com.aionn.payment.application.service.PaymentService;
import com.aionn.payment.domain.model.Payment;
import com.aionn.payment.domain.valueobject.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentTimeoutWorkerTest {

    @Mock
    private PaymentService paymentService;

    private PaymentTimeoutWorker worker;

    @BeforeEach
    void setUp() {
        worker = new PaymentTimeoutWorker(paymentService);
    }

    @Test
    void expireOneReturnsTrueWhenPaymentTimesOut() {
        Payment payment = mock(Payment.class);
        when(payment.getStatus()).thenReturn(PaymentStatus.FAILED);
        when(payment.getErrorCode()).thenReturn("PAYMENT_TIMEOUT");
        when(paymentService.expirePendingPayment("p-1")).thenReturn(payment);

        assertThat(worker.expireOne("p-1")).isTrue();
    }

    @Test
    void expireOneReturnsFalseWhenPaymentIsStillPending() {
        Payment payment = mock(Payment.class);
        when(payment.getStatus()).thenReturn(PaymentStatus.INITIATED);
        when(paymentService.expirePendingPayment("p-2")).thenReturn(payment);

        assertThat(worker.expireOne("p-2")).isFalse();
    }
}
