package com.aionn.payment.application.dto.payment.command;

import com.aionn.payment.domain.valueobject.PaymentGatewayKind;
import com.aionn.sharedkernel.application.command.Command;

import java.util.List;

public record InitiatePaymentCommand(
        String orderId,
        String userId,
        String paymentMethodId,
        PaymentGatewayKind gateway,
        String idempotencyKey,
        List<String> orderIds,
        String groupId,
        String paymentMethodToken,
        String returnUrl) implements Command {

    public InitiatePaymentCommand(String orderId, String userId, String paymentMethodId,
            PaymentGatewayKind gateway, String idempotencyKey) {
        this(orderId, userId, paymentMethodId, gateway, idempotencyKey, null, null, null, null);
    }

    public InitiatePaymentCommand(String orderId, String userId, String paymentMethodId,
            PaymentGatewayKind gateway, String idempotencyKey, List<String> orderIds, String groupId) {
        this(orderId, userId, paymentMethodId, gateway, idempotencyKey, orderIds, groupId, null, null);
    }

    public InitiatePaymentCommand(String orderId, String userId, String paymentMethodId,
            PaymentGatewayKind gateway, String idempotencyKey, List<String> orderIds, String groupId,
            String paymentMethodToken) {
        this(orderId, userId, paymentMethodId, gateway, idempotencyKey, orderIds, groupId, paymentMethodToken, null);
    }
}
