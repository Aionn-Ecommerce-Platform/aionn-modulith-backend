package com.aionn.shipping.application.service;

import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.contracts.port.inventory.WarehousePickupQueryPort;
import com.aionn.contracts.port.ordering.ReturnLookupPort;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.util.IdGenerator;
import com.aionn.shipping.application.port.out.ShipmentEventPersistencePort;
import com.aionn.shipping.application.port.out.ShipmentPersistencePort;
import com.aionn.shipping.domain.exception.ShippingErrorCode;
import com.aionn.shipping.domain.exception.ShippingException;
import com.aionn.shipping.domain.model.Shipment;
import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import com.aionn.shipping.domain.valueobject.ShipmentDimensions;
import com.aionn.shipping.domain.valueobject.ShipmentStatus;
import com.aionn.shipping.domain.valueobject.ShipmentType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;

/**
 * Books the reverse leg of a return: the carrier picks the parcel up at the
 * customer address and brings it back to the merchant warehouse.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ReturnPickupService {

    private final ShipmentPersistencePort shipmentPersistencePort;
    private final ShipmentEventPersistencePort shipmentEventPersistencePort;
    private final MerchantQueryPort merchantQueryPort;
    private final WarehousePickupQueryPort warehousePickupQueryPort;
    private final ReturnLookupPort returnLookupPort;
    private final EventPublisher eventPublisher;
    private final Clock clock;

    public Shipment createForReturn(String returnId, String ownerId) {
        String merchantId = merchantQueryPort.findMerchantIdByOwnerId(ownerId)
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.SHIPMENT_FORBIDDEN));
        ReturnLookupPort.ReturnSummary ret = returnLookupPort.findReturn(returnId)
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.SHIPMENT_NOT_FOUND,
                        "Return not found"));
        if (!merchantId.equals(ret.merchantId())) {
            throw new ShippingException(ShippingErrorCode.SHIPMENT_FORBIDDEN);
        }
        if (!"APPROVED".equals(ret.status())) {
            throw new ShippingException(ShippingErrorCode.SHIPMENT_INVALID_STATE,
                    "Return must be approved before booking a pickup");
        }
        if (ret.returnWarehouseId() == null || ret.returnWarehouseId().isBlank()) {
            throw new ShippingException(ShippingErrorCode.INVALID_ARGUMENT,
                    "Return has no destination warehouse");
        }

        List<Shipment> existing = activeReturnShipments(returnId);
        if (!existing.isEmpty()) {
            return existing.getFirst();
        }

        Shipment outbound = shipmentPersistencePort.findByOrderId(ret.orderId()).stream()
                .filter(shipment -> shipment.getType() == ShipmentType.OUTBOUND)
                .filter(shipment -> shipment.getStatus() != ShipmentStatus.CANCELLED)
                .min(Comparator.comparing(Shipment::getCreatedAt))
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.SHIPMENT_NOT_FOUND,
                        "Order has no outbound shipment to derive the pickup address from"));
        // Lock the outbound shipment to serialise concurrent approval/retry threads
        // for the same return, then re-check for an existing pickup.
        shipmentPersistencePort.findByIdForUpdate(outbound.getShipmentId());
        existing = activeReturnShipments(returnId);
        if (!existing.isEmpty()) {
            return existing.getFirst();
        }

        WarehousePickupQueryPort.PickupAddress warehouse = warehousePickupQueryPort
                .findPickupAddress(ret.returnWarehouseId())
                .filter(pickup -> pickup.merchantId() == null
                        || pickup.merchantId().equals(merchantId))
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.INVALID_ARGUMENT,
                        "Destination warehouse has no pickup address configured"));

        ShipmentAddress warehouseAddress = new ShipmentAddress(
                warehouse.name(), warehouse.phone(), warehouse.addressLine(),
                warehouse.wardCode(), warehouse.districtCode(), warehouse.provinceCode(), "VN");

        ShipmentDimensions dimensions = withFallbackBox(outbound.getDimensions());

        Shipment pickup = Shipment.requestReturn(
                IdGenerator.ulid(),
                returnId,
                ret.orderId(),
                merchantId,
                ret.userId(),
                outbound.getAddress(),
                warehouseAddress,
                dimensions,
                BigDecimal.ZERO,
                outbound.getCurrency(),
                ret.returnWarehouseId(),
                clock);
        Shipment saved = shipmentPersistencePort.save(pickup);
        shipmentEventPersistencePort.record(saved.getShipmentId(), ShipmentStatus.REQUESTED.name(),
                "Return pickup requested", null, clock.instant());
        eventPublisher.publish(pickup.pullEvents());
        return saved;
    }

    @Transactional(readOnly = true)
    public List<Shipment> listForReturn(String returnId, String ownerId) {
        String merchantId = merchantQueryPort.findMerchantIdByOwnerId(ownerId)
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.SHIPMENT_FORBIDDEN));
        ReturnLookupPort.ReturnSummary ret = returnLookupPort.findReturn(returnId)
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.SHIPMENT_NOT_FOUND,
                        "Return not found"));
        if (!merchantId.equals(ret.merchantId())) {
            throw new ShippingException(ShippingErrorCode.SHIPMENT_FORBIDDEN);
        }
        return shipmentPersistencePort.findByReturnId(returnId);
    }

    private List<Shipment> activeReturnShipments(String returnId) {
        return shipmentPersistencePort.findByReturnId(returnId).stream()
                .filter(shipment -> shipment.getStatus() != ShipmentStatus.CANCELLED)
                .toList();
    }

    private static ShipmentDimensions withFallbackBox(ShipmentDimensions source) {
        if (source.lengthCm() != null && source.widthCm() != null && source.heightCm() != null) {
            return source;
        }
        return new ShipmentDimensions(
                source.weightGram(),
                source.lengthCm() == null ? BigDecimal.TEN : source.lengthCm(),
                source.widthCm() == null ? BigDecimal.TEN : source.widthCm(),
                source.heightCm() == null ? BigDecimal.TEN : source.heightCm());
    }
}
