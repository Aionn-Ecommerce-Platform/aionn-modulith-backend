package com.aionn.shipping.infrastructure.integration;

import com.aionn.shipping.domain.model.Shipment;
import com.aionn.shipping.domain.exception.ShippingErrorCode;
import com.aionn.shipping.domain.exception.ShippingException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import com.aionn.shipping.application.dto.rate.result.ShippingQuoteResult;
import com.aionn.shipping.application.dto.shipment.command.CreateShipmentCommand;
import com.aionn.shipping.application.dto.shipment.command.QuoteShippingCommand;
import com.aionn.shipping.application.dto.shipment.result.ShipmentResult;
import com.aionn.shipping.application.port.in.shipment.RegisterShipmentInputPort;
import com.aionn.shipping.application.port.out.ShipmentPersistencePort;
import com.aionn.shipping.application.service.ReturnPickupService;
import com.aionn.shipping.application.service.ShipmentCarrierOrchestrator;
import com.aionn.shipping.application.service.ShipmentService;
import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.contracts.port.inventory.WarehousePickupQueryPort;
import com.aionn.contracts.port.ordering.ReturnLookupPort;
import com.aionn.contracts.port.shipping.ShippingFulfillmentPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component("shippingFulfillmentPortAdapter")
@RequiredArgsConstructor
public class ShippingFulfillmentAdapter implements ShippingFulfillmentPort {

    private final ShipmentService shipmentService;
    private final RegisterShipmentInputPort registerShipmentInputPort;
    private final ShipmentCarrierOrchestrator shipmentCarrierOrchestrator;
    private final ShipmentPersistencePort shipmentPersistencePort;
    private final ReturnPickupService returnPickupService;
    private final ReturnLookupPort returnLookupPort;
    private final MerchantQueryPort merchantQueryPort;
    private final WarehousePickupQueryPort warehousePickupQueryPort;

    @Override
    public QuoteResult quote(String orderId, String merchantId, Address address, String currency,
            List<Parcel> parcels, BigDecimal goodsSubtotal) {
        return quote(orderId, merchantId, address, currency, parcels, goodsSubtotal, "STANDARD");
    }

    @Override
    public QuoteResult quote(String orderId, String merchantId, Address address, String currency,
            List<Parcel> parcels, BigDecimal goodsSubtotal, String serviceCode) {
        BigDecimal total = BigDecimal.ZERO;
        String quotedCurrency = currency;
        for (Map.Entry<String, List<Parcel>> entry : groupByWarehouse(parcels).entrySet()) {
            ShippingQuoteResult result = shipmentService.quote(new QuoteShippingCommand(
                    orderId, pickupOrigin(entry.getKey(), merchantId), toShipmentAddress(address),
                    toCommandParcels(entry.getValue()), goodsSubtotal, currency, serviceCode));
            total = total.add(result.fee() == null ? BigDecimal.ZERO : result.fee());
            quotedCurrency = result.currency() == null ? quotedCurrency : result.currency();
        }
        return new QuoteResult(total, quotedCurrency);
    }

    @Override
    public List<RegistrationResult> createAndRegister(String orderId, String merchantId, String userId,
            Address address, BigDecimal codAmount, BigDecimal shippingFee,
            String currency, List<Parcel> parcels) {
        CreateShipmentCommand command = new CreateShipmentCommand(
                orderId, merchantId, null, userId, toShipmentAddress(address),
                toCommandParcels(parcels),
                codAmount, shippingFee, currency);

        List<Shipment> created = shipmentService.createShipmentsPerConsignment(command);
        List<RegistrationResult> results = new ArrayList<>(created.size());
        for (Shipment shipment : created) {
            try {
                // Each physical parcel has its own carrier tracking code/label.
                ShipmentResult registered = registerShipmentInputPort.executeByMerchant(
                        shipment.getShipmentId(), merchantId);
                results.add(new RegistrationResult(registered.shipmentId(), registered.trackingCode(),
                        registered.carrierOrderId(), registered.labelUrl()));
            } catch (RuntimeException ex) {
                compensate(created, ex);
                throw ex;
            }
        }
        return List.copyOf(results);
    }

    @Override
    public boolean hasPickedUpShipment(String orderId) {
        return shipmentService.hasPickedUpShipment(orderId);
    }

    @Override
    public boolean hasActiveShipment(String orderId) {
        return shipmentService.hasActiveShipment(orderId);
    }

    @Override
    public boolean hasUnregisteredShipment(String orderId) {
        return shipmentService.hasUnregisteredShipment(orderId);
    }

    @Override
    public boolean allShipmentsDelivered(String orderId) {
        return shipmentService.allShipmentsDelivered(orderId);
    }

    @Override
    public void cancelOpenShipments(String orderId, String reason) {
        for (Shipment shipment : shipmentPersistencePort.findByOrderId(orderId)) {
            if (!shipment.isCancellable()) {
                continue;
            }
            shipmentCarrierOrchestrator.cancelShipmentSystem(shipment.getShipmentId(), reason);
        }
    }

    @Override
    public String createReturnPickup(String returnId) {
        ReturnLookupPort.ReturnSummary ret = returnLookupPort.findReturn(returnId)
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.SHIPMENT_NOT_FOUND,
                        "Return not found"));
        String ownerId = merchantQueryPort.findOwnerIdByMerchantId(ret.merchantId())
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.SHIPMENT_FORBIDDEN));
        return returnPickupService.createForReturn(returnId, ownerId).getShipmentId();
    }

    private void compensate(List<Shipment> created, RuntimeException cause) {
        for (Shipment orphan : created) {
            try {
                Shipment latest = shipmentService.loadShipment(orphan.getShipmentId());
                if (latest.getTrackingCode() != null) {
                    shipmentCarrierOrchestrator.cancelShipmentSystem(
                            latest.getShipmentId(), "carrier-registration-failed");
                } else if (latest.isCancellable()) {
                    shipmentService.applyCancel(latest.getShipmentId(), "carrier-registration-failed");
                }
            } catch (RuntimeException compensateEx) {
                log.error("Failed to compensate shipment {} after carrier registration failed",
                        orphan.getShipmentId(), compensateEx);
                cause.addSuppressed(compensateEx);
            }
        }
    }

    private List<QuoteShippingCommand.Parcel> toCommandParcels(List<Parcel> parcels) {
        if (parcels == null) {
            return List.of();
        }
        return parcels.stream()
                .map(p -> new QuoteShippingCommand.Parcel(
                        p.skuId(), p.weightGram(), p.lengthCm(), p.widthCm(), p.heightCm(),
                        p.qty(), p.warehouseId()))
                .toList();
    }

    private Map<String, List<Parcel>> groupByWarehouse(List<Parcel> parcels) {
        Map<String, List<Parcel>> groups = new LinkedHashMap<>();
        if (parcels == null) {
            return groups;
        }
        for (Parcel parcel : parcels) {
            String key = parcel.warehouseId() == null ? "" : parcel.warehouseId();
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(parcel);
        }
        return groups;
    }

    private ShipmentAddress pickupOrigin(String warehouseId, String merchantId) {
        if (warehouseId == null || warehouseId.isBlank()) {
            return null;
        }
        return warehousePickupQueryPort.findPickupAddress(warehouseId)
                .filter(pickup -> merchantId == null || merchantId.equals(pickup.merchantId()))
                .map(pickup -> new ShipmentAddress(
                        pickup.name(),
                        pickup.phone(),
                        pickup.addressLine(),
                        pickup.wardCode(),
                        pickup.districtCode(),
                        pickup.provinceCode(),
                        "VN"))
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.SHIPMENT_INVALID_STATE,
                        "Warehouse " + warehouseId + " has no valid pickup address"));
    }

    private ShipmentAddress toShipmentAddress(Address addr) {
        if (addr == null) {
            return null;
        }
        return new ShipmentAddress(
                addr.fullName(),
                addr.phone(),
                addr.addressLine(),
                addr.wardCode(),
                addr.districtCode(),
                addr.provinceCode(),
                addr.countryCode());
    }
}
