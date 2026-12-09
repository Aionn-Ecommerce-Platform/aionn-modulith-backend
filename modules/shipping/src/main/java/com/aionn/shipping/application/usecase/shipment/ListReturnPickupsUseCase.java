package com.aionn.shipping.application.usecase.shipment;

import com.aionn.shipping.application.dto.shipment.result.ShipmentResult;
import com.aionn.shipping.application.mapper.ShipmentResultMapper;
import com.aionn.shipping.application.port.in.shipment.ListReturnPickupsInputPort;
import com.aionn.shipping.application.service.ReturnPickupService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ListReturnPickupsUseCase implements ListReturnPickupsInputPort {

    private final ReturnPickupService returnPickupService;
    private final ShipmentResultMapper shipmentResultMapper;

    @Override
    @Transactional(readOnly = true)
    public List<ShipmentResult> execute(String returnId, String ownerId) {
        return returnPickupService.listForReturn(returnId, ownerId).stream()
                .map(shipmentResultMapper::toResult)
                .toList();
    }
}
