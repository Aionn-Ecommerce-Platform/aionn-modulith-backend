package com.aionn.shipping.adapter.rest.mapper.shipment;

import com.aionn.shipping.adapter.rest.dto.shipment.request.CancelShipmentRequest;
import com.aionn.shipping.adapter.rest.dto.shipment.request.CreateShipmentRequest;
import com.aionn.shipping.adapter.rest.dto.shipment.request.QuoteShippingRequest;
import com.aionn.shipping.adapter.rest.dto.shipment.request.ResolveIssueRequest;
import com.aionn.shipping.adapter.rest.dto.shipment.response.ShipmentEventResponse;
import com.aionn.shipping.adapter.rest.dto.shipment.response.ShipmentResponse;
import com.aionn.shipping.application.dto.shipment.command.CancelShipmentCommand;
import com.aionn.shipping.application.dto.shipment.command.CreateShipmentFromItemsCommand;
import com.aionn.shipping.application.dto.shipment.command.FetchLabelCommand;
import com.aionn.shipping.application.dto.shipment.command.ResolveIssueCommand;
import com.aionn.shipping.application.dto.shipment.command.ShipmentItem;
import com.aionn.shipping.application.dto.shipment.result.ShipmentEventResult;
import com.aionn.shipping.application.dto.shipment.result.ShipmentResult;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface ShipmentDtoMapper {
    ShipmentResponse toResponse(ShipmentResult result);
    List<ShipmentResponse> toResponses(List<ShipmentResult> results);

    ShipmentEventResponse toResponse(ShipmentEventResult result);
    List<ShipmentEventResponse> toEventResponses(List<ShipmentEventResult> results);

    CancelShipmentCommand toCommand(CancelShipmentRequest request, String shipmentId, String ownerId);

    ResolveIssueCommand toCommand(ResolveIssueRequest request, String shipmentId);

    default List<ShipmentItem> toQuoteItems(QuoteShippingRequest request) {
        return request.items().stream()
                .map(item -> new ShipmentItem(item.skuId(), item.qty()))
                .toList();
    }

    default CreateShipmentFromItemsCommand toCreateShipmentCommand(
            String ownerId, CreateShipmentRequest request) {
        List<ShipmentItem> items = request.items().stream()
                .map(item -> new ShipmentItem(item.skuId(), item.qty()))
                .toList();
        return new CreateShipmentFromItemsCommand(
                request.orderId(), ownerId, request.userId(), request.address(), items,
                request.codAmount(), request.shippingFee(), request.currency());
    }

    default FetchLabelCommand toFetchLabelCommand(String shipmentId, String ownerId) {
        return new FetchLabelCommand(shipmentId, ownerId);
    }
}
