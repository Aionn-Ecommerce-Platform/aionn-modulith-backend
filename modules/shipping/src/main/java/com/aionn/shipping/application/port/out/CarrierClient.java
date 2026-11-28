package com.aionn.shipping.application.port.out;

import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import com.aionn.shipping.domain.valueobject.ShipmentDimensions;

import java.math.BigDecimal;
import java.time.Instant;

public interface CarrierClient {

    default Quote quote(ShipmentAddress address, ShipmentDimensions dimensions, String currency) {
        return quote(null, address, dimensions, currency);
    }

    Quote quote(ShipmentAddress origin, ShipmentAddress address,
            ShipmentDimensions dimensions, String currency);

    default Registration register(String shipmentId, String orderId, ShipmentAddress address,
            ShipmentDimensions dimensions, BigDecimal codAmount, BigDecimal shippingFee, String currency) {
        return register(shipmentId, orderId, null, address, dimensions, codAmount, shippingFee, currency);
    }

    Registration register(String shipmentId, String orderId, ShipmentAddress origin,
            ShipmentAddress address, ShipmentDimensions dimensions, BigDecimal codAmount,
            BigDecimal shippingFee, String currency);

    /**
     * Books a reverse pickup: the carrier collects at the customer address and
     * delivers back to the merchant warehouse. The merchant pays the fee, so no
     * COD is collected.
     */
    default Registration registerReturn(String pickupId, String returnId,
            ShipmentAddress customerAddress, ShipmentAddress warehouseAddress,
            ShipmentDimensions dimensions, String currency) {
        return register(pickupId, returnId, customerAddress, warehouseAddress,
                dimensions, BigDecimal.ZERO, BigDecimal.ZERO, currency);
    }

    String fetchLabel(String trackingCode);

    void cancel(String trackingCode, String reason);

    /**
     * Fetch the latest order detail from the carrier (used by the polling
     * worker when no webhook is configured).
     */
    OrderDetail fetchOrderDetail(String trackingCode);

    record Quote(BigDecimal fee, String currency, String zoneCode, String detail,
            Instant expectedDeliveryDate, Instant orderDate) {
    }

    record Registration(String trackingCode, String carrierOrderId, Instant expectedDate) {
    }

    record OrderDetail(
            String status,
            String currentLocation,
            String shipperName,
            String shipperPhone,
            String signatureUrl,
            String reason,
            String warehouseId,
            Instant expectedDeliveryDate) {
    }
}
