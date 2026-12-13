package com.aionn.payment.application.port.in.payment;

import com.aionn.payment.application.dto.payment.result.PaymentResult;

public interface CancelPaymentInputPort {
    PaymentResult execute(String paymentId, String userId, String reason);
}
