package com.aionn.payment.application.dto.payment.command;

import com.aionn.sharedkernel.application.command.Command;

import java.math.BigDecimal;

public record RefundPaymentCommand(
        String paymentId,
        BigDecimal amount,
        String currency,
        String reason,
        String idempotencyKey,
        boolean adminInitiated) implements Command {

    public RefundPaymentCommand(
            String paymentId,
            BigDecimal amount,
            String currency,
            String reason,
            String idempotencyKey) {
        this(paymentId, amount, currency, reason, idempotencyKey, false);
    }
}
