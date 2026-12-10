package com.aionn.shipping.application.dto.shipment.command;

import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import com.aionn.sharedkernel.application.command.Command;

import java.math.BigDecimal;
import java.util.List;

public record QuoteShippingCommand(
        String orderId,
        ShipmentAddress origin,
        ShipmentAddress address,
        List<Parcel> parcels,
        BigDecimal goodsSubtotal,
        String currency,
        String serviceCode) implements Command {

    public QuoteShippingCommand {
        if (serviceCode == null || serviceCode.isBlank()) {
            serviceCode = "STANDARD";
        }
    }

    public QuoteShippingCommand(String orderId, ShipmentAddress address, List<Parcel> parcels, String currency) {
        this(orderId, null, address, parcels, null, currency, "STANDARD");
    }

    public QuoteShippingCommand(String orderId, ShipmentAddress address, List<Parcel> parcels,
            BigDecimal goodsSubtotal, String currency) {
        this(orderId, null, address, parcels, goodsSubtotal, currency, "STANDARD");
    }

    public record Parcel(
            String skuId,
            Integer weightGram,
            BigDecimal lengthCm,
            BigDecimal widthCm,
            BigDecimal heightCm,
            int qty,
            String warehouseId) {

        public Parcel(String skuId, Integer weightGram, BigDecimal lengthCm,
                BigDecimal widthCm, BigDecimal heightCm, int qty) {
            this(skuId, weightGram, lengthCm, widthCm, heightCm, qty, null);
        }
    }
}
