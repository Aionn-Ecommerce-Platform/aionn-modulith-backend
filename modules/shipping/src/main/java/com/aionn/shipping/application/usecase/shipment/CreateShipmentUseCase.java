package com.aionn.shipping.application.usecase.shipment;

import com.aionn.shipping.application.dto.shipment.command.CreateShipmentCommand;
import com.aionn.shipping.application.dto.shipment.command.CreateShipmentFromItemsCommand;
import com.aionn.shipping.application.dto.shipment.command.QuoteShippingCommand;
import com.aionn.shipping.application.dto.shipment.result.ShipmentResult;
import com.aionn.shipping.application.mapper.ShipmentResultMapper;
import com.aionn.shipping.application.port.in.shipment.CreateShipmentInputPort;
import com.aionn.shipping.application.service.ParcelResolver;
import com.aionn.shipping.application.service.ShipmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CreateShipmentUseCase implements CreateShipmentInputPort {

    private final ShipmentService shipmentService;
    private final ParcelResolver parcelResolver;
    private final ShipmentResultMapper shipmentResultMapper;

    @Override
    @Transactional
    public ShipmentResult execute(CreateShipmentCommand command) {
        return shipmentResultMapper.toResult(shipmentService.createShipment(command));
    }

    @Override
    @Transactional
    public ShipmentResult executeFromItems(CreateShipmentFromItemsCommand command) {
        List<QuoteShippingCommand.Parcel> parcels = parcelResolver.resolveParcels(command.items());
        CreateShipmentCommand shipmentCommand = new CreateShipmentCommand(
                command.orderId(), null, command.ownerId(), command.userId(), command.address(),
                parcels, command.codAmount(), command.shippingFee(), command.currency());
        return shipmentResultMapper.toResult(shipmentService.createShipment(shipmentCommand));
    }
}
