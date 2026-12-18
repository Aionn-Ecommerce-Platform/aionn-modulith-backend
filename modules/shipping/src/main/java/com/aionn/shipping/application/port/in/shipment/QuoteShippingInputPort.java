package com.aionn.shipping.application.port.in.shipment;

import java.math.BigDecimal;

import com.aionn.shipping.application.dto.rate.result.ShippingQuoteResult;
import com.aionn.shipping.application.dto.shipment.command.QuoteShippingCommand;
import com.aionn.shipping.application.dto.shipment.command.ShipmentItem;
import com.aionn.shipping.domain.valueobject.ShipmentAddress;

import java.util.List;

public interface QuoteShippingInputPort {
    ShippingQuoteResult execute(QuoteShippingCommand command);





    ShippingQuoteResult executeForItems(String orderId, ShipmentAddress address,
            List<ShipmentItem> items, BigDecimal goodsSubtotal, String currency);
}
