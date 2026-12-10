package com.aionn.shipping.application.port.in.shipment;

import com.aionn.shipping.application.dto.shipment.result.ShipmentResult;

import java.util.List;

public interface ListReturnPickupsInputPort {

    List<ShipmentResult> execute(String returnId, String ownerId);
}
