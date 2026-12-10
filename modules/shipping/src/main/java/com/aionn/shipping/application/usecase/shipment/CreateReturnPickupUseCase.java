package com.aionn.shipping.application.usecase.shipment;

import com.aionn.shipping.application.dto.shipment.result.ShipmentResult;
import com.aionn.shipping.application.mapper.ShipmentResultMapper;
import com.aionn.shipping.application.port.in.shipment.CreateReturnPickupInputPort;
import com.aionn.shipping.application.service.ReturnPickupService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CreateReturnPickupUseCase implements CreateReturnPickupInputPort {

    private final ReturnPickupService returnPickupService;
    private final ShipmentResultMapper shipmentResultMapper;

    @Override
    @Transactional
    public ShipmentResult execute(String returnId, String ownerId) {
        return shipmentResultMapper.toResult(returnPickupService.createForReturn(returnId, ownerId));
    }
}
