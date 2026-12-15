package com.aionn.payment.infrastructure.scheduling;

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

    public boolean expireOne(String paymentId) {
        Payment payment = paymentService.expirePendingPayment(paymentId);
        boolean expired = payment.getStatus() == PaymentStatus.FAILED
                && "PAYMENT_TIMEOUT".equals(payment.getErrorCode());
        if (expired) {
            log.info("Timed out pending payment {}", paymentId);
        }
        return expired;
    }
}
