package com.aionn.payment.domain.model;

import com.aionn.payment.domain.valueobject.CodReconciliationStatus;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;

@Getter
public class CodReconciliation {

    private final String codId;
    private final String orderId;
    private final String shipmentId;
    private final String merchantId;
    private final String trackingCode;
    private final BigDecimal expectedAmount;
    private final String currency;

    private BigDecimal collectedAmount;
    private BigDecimal carrierFee;
    private BigDecimal netAmount;
    private CodReconciliationStatus status;
    private String remittanceRef;
    private String note;
    private Instant remittedAt;
    private final Instant createdAt;
    private Instant updatedAt;

    public CodReconciliation(
            String codId,
            String orderId,
            String shipmentId,
            String merchantId,
            String trackingCode,
            BigDecimal expectedAmount,
            String currency,
            BigDecimal collectedAmount,
            BigDecimal carrierFee,
            BigDecimal netAmount,
            CodReconciliationStatus status,
            String remittanceRef,
            String note,
            Instant remittedAt,
            Instant createdAt,
            Instant updatedAt) {
        this.codId = codId;
        this.orderId = orderId;
        this.shipmentId = shipmentId;
        this.merchantId = merchantId;
        this.trackingCode = trackingCode;
        this.expectedAmount = expectedAmount;
        this.currency = currency;
        this.collectedAmount = collectedAmount;
        this.carrierFee = carrierFee;
        this.netAmount = netAmount;
        this.status = status;
        this.remittanceRef = remittanceRef;
        this.note = note;
        this.remittedAt = remittedAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static CodReconciliation pending(
            String codId,
            String orderId,
            String shipmentId,
            String merchantId,
            String trackingCode,
            BigDecimal expectedAmount,
            String currency,
            Clock clock) {
        Instant now = clock.instant();
        return new CodReconciliation(codId, orderId, shipmentId, merchantId, trackingCode,
                expectedAmount, currency, null, BigDecimal.ZERO, null,
                CodReconciliationStatus.PENDING, null, null, null, now, now);
    }

    public void reconcile(BigDecimal collected, BigDecimal fee, String ref, String note, Clock clock) {
        this.collectedAmount = collected;
        this.carrierFee = fee == null ? BigDecimal.ZERO : fee;
        this.netAmount = collected == null ? BigDecimal.ZERO : collected.subtract(this.carrierFee);
        this.remittanceRef = ref;
        this.note = note;
        this.remittedAt = clock.instant();
        this.updatedAt = this.remittedAt;
        this.status = collected != null && expectedAmount != null
                && collected.compareTo(expectedAmount) >= 0
                ? CodReconciliationStatus.REMITTED
                : CodReconciliationStatus.MISMATCH;
    }
}
