package com.aionn.shipping.application.port.in.shipment;

import com.aionn.shipping.application.dto.shipment.command.CreateShipmentCommand;
import com.aionn.shipping.application.dto.shipment.command.CreateShipmentFromItemsCommand;
import com.aionn.shipping.application.dto.shipment.result.ShipmentResult;

public interface CreateShipmentInputPort {
    ShipmentResult execute(CreateShipmentCommand command);

    /**
     * Creates a shipment from catalog SKUs; the application layer resolves each
     * parcel's weight and dimensions before booking.
     */
    ShipmentResult executeFromItems(CreateShipmentFromItemsCommand command);
}
