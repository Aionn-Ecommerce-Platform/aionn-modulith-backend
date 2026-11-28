package com.aionn.shipping.infrastructure.persistence.mapper;

import com.aionn.shipping.domain.model.Shipment;
import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import com.aionn.shipping.domain.valueobject.ShipmentDimensions;
import com.aionn.shipping.domain.valueobject.ShipmentStatus;
import com.aionn.shipping.domain.valueobject.ShipmentType;
import com.aionn.shipping.infrastructure.persistence.entity.ShipmentEntity;
import org.springframework.stereotype.Component;

@Component
public class ShipmentDomainMapper {

        public Shipment toDomain(ShipmentEntity e) {
                ShipmentAddress address = new ShipmentAddress(
                                e.getToFullName(), e.getToPhone(), e.getToAddressLine(),
                                e.getToWardCode(), e.getToDistrictId(), e.getToProvinceCode(), e.getToCountryCode());
                ShipmentDimensions dimensions = new ShipmentDimensions(
                                e.getWeightGram(), e.getLengthCm(), e.getWidthCm(), e.getHeightCm());
                ShipmentAddress origin = e.getFromAddressLine() == null ? null : new ShipmentAddress(
                                e.getFromFullName(), e.getFromPhone(), e.getFromAddressLine(),
                                e.getFromWardCode(), e.getFromDistrictId(), e.getFromProvinceCode(), "VN");
                return new Shipment(
                                e.getShipmentId(), e.getOrderId(), e.getMerchantId(), e.getUserId(),
                                address, dimensions,
                                e.getCodAmount(), e.getShippingFee(), e.getCurrency(),
                                e.getTrackingCode(), e.getCarrierOrderId(), e.getLabelUrl(),
                                e.getCurrentLocation(), e.getShipperName(), e.getShipperPhone(), e.getSignatureUrl(),
                                e.getAttemptCount(), e.getLastFailureReason(), e.getIssueType(), e.getIssueResolution(),
                                e.getExpectedDeliveryDate(),
                                ShipmentStatus.valueOf(e.getStatus()),
                                e.getCreatedAt(), e.getUpdatedAt(),
                                e.getRegisteredAt(), e.getPickedAt(), e.getInTransitAt(),
                                e.getOutForDeliveryAt(), e.getDeliveredAt(),
                                e.getCancelledAt(), e.getReturnedAt(), e.getWarehouseId(),
                                ShipmentType.valueOf(e.getShipmentType() == null ? "OUTBOUND" : e.getShipmentType()),
                                e.getReturnId(), origin);
        }

        public ShipmentEntity toEntity(Shipment s, ShipmentEntity existing) {
                ShipmentEntity entity = existing != null ? existing
                                : ShipmentEntity.builder()
                                                .shipmentId(s.getShipmentId())
                                                .orderId(s.getOrderId())
                                                .merchantId(s.getMerchantId())
                                                .userId(s.getUserId())
                                                .weightGram(s.getDimensions().weightGram())
                                                .lengthCm(s.getDimensions().lengthCm())
                                                .widthCm(s.getDimensions().widthCm())
                                                .heightCm(s.getDimensions().heightCm())
                                                .toFullName(s.getAddress().fullName())
                                                .toPhone(s.getAddress().phone())
                                                .toAddressLine(s.getAddress().addressLine())
                                                .toWardCode(s.getAddress().wardCode())
                                                .toDistrictId(s.getAddress().districtId())
                                                .toProvinceCode(s.getAddress().provinceCode())
                                                .toCountryCode(s.getAddress().countryCode())
                                                .build();
                entity.setTrackingCode(s.getTrackingCode());
                entity.setWarehouseId(s.getWarehouseId());
                entity.setShipmentType(s.getType().name());
                entity.setReturnId(s.getReturnId());
                if (s.getOrigin() != null) {
                        entity.setFromFullName(s.getOrigin().fullName());
                        entity.setFromPhone(s.getOrigin().phone());
                        entity.setFromAddressLine(s.getOrigin().addressLine());
                        entity.setFromWardCode(s.getOrigin().wardCode());
                        entity.setFromDistrictId(s.getOrigin().districtId());
                        entity.setFromProvinceCode(s.getOrigin().provinceCode());
                }
                entity.setCarrierOrderId(s.getCarrierOrderId());
                entity.setLabelUrl(s.getLabelUrl());
                entity.setCodAmount(s.getCodAmount());
                entity.setShippingFee(s.getShippingFee());
                entity.setCurrency(s.getCurrency());
                entity.setCurrentLocation(s.getCurrentLocation());
                entity.setShipperName(s.getShipperName());
                entity.setShipperPhone(s.getShipperPhone());
                entity.setSignatureUrl(s.getSignatureUrl());
                entity.setAttemptCount(s.getAttemptCount());
                entity.setLastFailureReason(s.getLastFailureReason());
                entity.setIssueType(s.getIssueType());
                entity.setIssueResolution(s.getIssueResolution());
                entity.setExpectedDeliveryDate(s.getExpectedDeliveryDate());
                entity.setStatus(s.getStatus().name());
                entity.setPickedAt(s.getPickedAt());
                entity.setRegisteredAt(s.getRegisteredAt());
                entity.setInTransitAt(s.getInTransitAt());
                entity.setOutForDeliveryAt(s.getOutForDeliveryAt());
                entity.setDeliveredAt(s.getDeliveredAt());
                entity.setCancelledAt(s.getCancelledAt());
                entity.setReturnedAt(s.getReturnedAt());
                return entity;
        }
}
