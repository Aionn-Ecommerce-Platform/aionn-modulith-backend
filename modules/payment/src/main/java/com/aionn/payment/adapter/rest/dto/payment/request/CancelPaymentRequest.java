package com.aionn.payment.adapter.rest.dto.payment.request;

import jakarta.validation.constraints.Size;

public record CancelPaymentRequest(
        @Size(max = 255) String reason) {
}
