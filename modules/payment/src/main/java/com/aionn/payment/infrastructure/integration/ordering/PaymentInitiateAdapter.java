package com.aionn.payment.infrastructure.integration.ordering;

import com.aionn.payment.application.dto.payment.PaymentInitiation;
import com.aionn.payment.application.dto.payment.command.InitiatePaymentCommand;
import com.aionn.payment.application.dto.payment.command.RefundPaymentCommand;
import com.aionn.payment.application.service.PaymentService;
import com.aionn.payment.domain.exception.PaymentErrorCode;
import com.aionn.payment.domain.exception.PaymentException;
import com.aionn.payment.domain.model.Payment;
import com.aionn.payment.domain.valueobject.PaymentGatewayKind;
import com.aionn.payment.domain.valueobject.PaymentStatus;
import com.aionn.contracts.port.payment.PaymentInitiatePort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
@RequiredArgsConstructor
public class PaymentInitiateAdapter implements PaymentInitiatePort {

    private final PaymentService paymentService;

    @Override
    public InitResult initPayment(String orderId, String userId, String paymentMethodId,
            BigDecimal amount, String currency, String gatewayKind, String idempotencyKey) {
        PaymentGatewayKind kind = gatewayKind == null
                ? PaymentGatewayKind.STRIPE
                : PaymentGatewayKind.valueOf(gatewayKind.toUpperCase());
        PaymentInitiation initiation = paymentService.initiate(new InitiatePaymentCommand(
                orderId, userId, paymentMethodId, kind, idempotencyKey));
        Payment payment = initiation.payment();
        boolean captured = payment.getStatus() == PaymentStatus.PAID;
        return new InitResult(payment.getPaymentId(), initiation.redirectUrl(), captured);
    }

    @Override
    public TokenInitResult initPaymentWithSavedMethod(String orderId, String userId, String paymentMethodId,
            String gatewayKind, String idempotencyKey, String returnUrl) {
        PaymentGatewayKind kind = gatewayKind == null || gatewayKind.isBlank()
                ? PaymentGatewayKind.STRIPE
                : PaymentGatewayKind.valueOf(gatewayKind.toUpperCase());
        if (kind != PaymentGatewayKind.STRIPE) {
            throw new PaymentException(PaymentErrorCode.INVALID_ARGUMENT,
                    "Saved payment methods are only supported for STRIPE");
        }
        if (paymentMethodId == null || paymentMethodId.isBlank()) {
            throw new PaymentException(PaymentErrorCode.INVALID_ARGUMENT, "paymentMethodId is required");
        }
        PaymentInitiation initiation = paymentService.initiate(new InitiatePaymentCommand(
                orderId, userId, paymentMethodId, kind, idempotencyKey, null, null, null, returnUrl));
        return toTokenResult(initiation, initiation.payment());
    }

    @Override
    public TokenInitResult initRedirectPayment(String orderId, String userId, String gatewayKind,
            String idempotencyKey, String returnUrl) {
        PaymentGatewayKind kind = gatewayKind == null || gatewayKind.isBlank()
                ? PaymentGatewayKind.VNPAY
                : PaymentGatewayKind.valueOf(gatewayKind.toUpperCase());
        // Only VNPay completes through a hosted redirect page; Stripe uses the tokenized flow.
        if (kind != PaymentGatewayKind.VNPAY) {
            throw new PaymentException(PaymentErrorCode.INVALID_ARGUMENT,
                    "Redirect payment is only supported for VNPAY");
        }
        PaymentInitiation initiation = paymentService.initiate(new InitiatePaymentCommand(
                orderId, userId, null, kind, idempotencyKey, null, null, null, returnUrl));
        return toTokenResult(initiation, initiation.payment());
    }

    @Override
    public TokenInitResult syncTokenPayment(String paymentId, String userId) {
        Payment payment = paymentService.sync(paymentId, userId);
        return toTokenResult(new PaymentInitiation(payment, null, null), payment);
    }

    private static TokenInitResult toTokenResult(PaymentInitiation initiation, Payment payment) {
        return new TokenInitResult(
                payment.getPaymentId(),
                payment.getStatus().name(),
                payment.getStatus() == PaymentStatus.PAID,
                initiation.redirectUrl(),
                initiation.clientSecret(),
                payment.getErrorCode(),
                payment.getErrorReason());
    }

    @Override
    public void refund(String paymentId, BigDecimal amount, String currency, String reason, String idempotencyKey) {
        paymentService.refund(new RefundPaymentCommand(paymentId, amount, currency, reason, idempotencyKey));
    }

    @Override
    public int cancelPendingForOrder(String orderId, String reasonCode, String reason) {
        return paymentService.cancelPendingForOrder(orderId, reasonCode, reason);
    }
}
