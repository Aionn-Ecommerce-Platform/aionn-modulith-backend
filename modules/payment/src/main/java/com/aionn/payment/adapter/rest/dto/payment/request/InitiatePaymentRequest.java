package com.aionn.payment.adapter.rest.dto.payment.request;

import com.aionn.payment.domain.valueobject.PaymentGatewayKind;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record InitiatePaymentRequest(
        String orderId,
        String groupId,
        List<String> orderIds,
        String paymentMethodId,
        @NotNull PaymentGatewayKind gateway,
        @NotBlank @Size(max = 100) String idempotencyKey) {

    /** A single order or a multi-merchant order group is required. */
    @AssertTrue(message = "orderId or orderIds is required")
    public boolean isOrderReferencePresent() {
        return (orderId != null && !orderId.isBlank())
                || (orderIds != null && !orderIds.isEmpty());
    }
}
