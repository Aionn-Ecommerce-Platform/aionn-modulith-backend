package com.aionn.shipping.adapter.rest.dto.shipment.request;

import java.math.BigDecimal;

import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

public record QuoteShippingRequest(
        String orderId,
        @NotNull @Valid ShipmentAddress address,
        @NotEmpty @Valid List<Item> items,

        @PositiveOrZero BigDecimal goodsSubtotal,
        @Size(min = 3, max = 3) String currency) {





    public record Item(@NotNull String skuId, @Positive int qty) {
    }
}
