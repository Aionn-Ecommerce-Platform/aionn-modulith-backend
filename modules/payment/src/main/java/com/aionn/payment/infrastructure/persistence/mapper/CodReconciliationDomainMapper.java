package com.aionn.payment.infrastructure.persistence.mapper;

import com.aionn.payment.domain.model.CodReconciliation;
import com.aionn.payment.domain.valueobject.CodReconciliationStatus;
import com.aionn.payment.infrastructure.persistence.entity.CodReconciliationEntity;
import org.springframework.stereotype.Component;

@Component
public class CodReconciliationDomainMapper {

    public CodReconciliation toDomain(CodReconciliationEntity e) {
        return new CodReconciliation(
                e.getCodId(), e.getOrderId(), e.getShipmentId(), e.getMerchantId(),
                e.getTrackingCode(), e.getExpectedAmount(), e.getCurrency(),
                e.getCollectedAmount(), e.getCarrierFee(), e.getNetAmount(),
                CodReconciliationStatus.valueOf(e.getStatus()),
                e.getRemittanceRef(), e.getNote(), e.getRemittedAt(),
                e.getCreatedAt(), e.getUpdatedAt());
    }

    public CodReconciliationEntity toEntity(CodReconciliation d, CodReconciliationEntity existing) {
        CodReconciliationEntity e = existing != null ? existing
                : CodReconciliationEntity.builder().codId(d.getCodId()).build();
        e.setOrderId(d.getOrderId());
        e.setShipmentId(d.getShipmentId());
        e.setMerchantId(d.getMerchantId());
        e.setTrackingCode(d.getTrackingCode());
        e.setExpectedAmount(d.getExpectedAmount());
        e.setCollectedAmount(d.getCollectedAmount());
        e.setCarrierFee(d.getCarrierFee());
        e.setNetAmount(d.getNetAmount());
        e.setCurrency(d.getCurrency());
        e.setStatus(d.getStatus().name());
        e.setRemittanceRef(d.getRemittanceRef());
        e.setNote(d.getNote());
        e.setRemittedAt(d.getRemittedAt());
        return e;
    }
}
