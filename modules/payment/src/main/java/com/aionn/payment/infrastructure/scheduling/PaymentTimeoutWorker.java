package com.aionn.payment.infrastructure.scheduling;

import com.aionn.payment.application.port.out.observability.PaymentMetricsPort;
import com.aionn.payment.application.service.PaymentService;
import com.aionn.payment.domain.model.Payment;
import com.aionn.payment.domain.valueobject.PaymentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentTimeoutWorker {

    private final PaymentService paymentService;
    private final PaymentMetricsPort metrics;

    public boolean expireOne(String paymentId) {
        try {
            Payment payment = paymentService.expirePendingPayment(paymentId);
            String gateway = payment.getGateway().name().toLowerCase();
            boolean expired = payment.getStatus() == PaymentStatus.FAILED
                    && "PAYMENT_TIMEOUT".equals(payment.getErrorCode());
            String outcome;
            if (expired) {
                outcome = "expired";
            } else if (payment.getStatus() == PaymentStatus.PAID) {
                outcome = "paid";
            } else if (payment.getStatus() == PaymentStatus.FAILED) {
                outcome = "failed";
            } else {
                outcome = "pending";
            }
            metrics.timeoutOutcome(gateway, outcome);
            if (expired) {
                log.info("Timed out pending payment {}", paymentId);
            }
            return expired;
        } catch (RuntimeException ex) {
            metrics.timeoutOutcome("unknown", "error");
            throw ex;
        }
    }
}
