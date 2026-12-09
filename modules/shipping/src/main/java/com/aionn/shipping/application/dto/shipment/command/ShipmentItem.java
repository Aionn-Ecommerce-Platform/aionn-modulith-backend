package com.aionn.shipping.application.dto.shipment.command;

/** One line to ship; parcel dimensions are resolved from the catalog server-side. */
public record ShipmentItem(String skuId, int qty) {
}
