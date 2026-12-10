package com.aionn.payment.adapter.rest.dto.payout.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record ReconcileCodRequest(
        @NotNull @DecimalMin("0") BigDecimal collectedAmount,
        @DecimalMin("0") BigDecimal carrierFee,
        String remittanceRef,
        String note) {
}
