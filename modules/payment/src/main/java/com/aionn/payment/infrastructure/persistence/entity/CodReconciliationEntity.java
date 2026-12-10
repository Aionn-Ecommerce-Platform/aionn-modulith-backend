package com.aionn.payment.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "cod_reconciliations")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CodReconciliationEntity {

    @Id
    @Column(name = "cod_id", length = 50)
    private String codId;

    @Column(name = "order_id", length = 50, nullable = false, unique = true)
    private String orderId;

    @Column(name = "shipment_id", length = 50)
    private String shipmentId;

    @Column(name = "merchant_id", length = 50, nullable = false)
    private String merchantId;

    @Column(name = "tracking_code", length = 100)
    private String trackingCode;

    @Column(name = "expected_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal expectedAmount;

    @Column(name = "collected_amount", precision = 18, scale = 2)
    private BigDecimal collectedAmount;

    @Column(name = "carrier_fee", precision = 18, scale = 2)
    private BigDecimal carrierFee;

    @Column(name = "net_amount", precision = 18, scale = 2)
    private BigDecimal netAmount;

    @Column(name = "currency", length = 3, nullable = false)
    private String currency;

    @Column(name = "status", length = 20, nullable = false)
    private String status;

    @Column(name = "remittance_ref", length = 100)
    private String remittanceRef;

    @Column(name = "note", columnDefinition = "TEXT")
    private String note;

    @Column(name = "remitted_at")
    private Instant remittedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;
}
