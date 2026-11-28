package com.aionn.ordering.application.dto.order.command;

import com.aionn.ordering.domain.valueobject.ShippingAddress;
import com.aionn.sharedkernel.application.command.Command;

import java.util.List;
import java.util.Map;

public record PlaceOrderCommand(
        String userId,
        String addressId,
        String paymentMethodId,
        String currency,
        ShippingAddress shippingAddressSnapshot,
        List<String> selectedSkuIds,
        String gateway,
        String idempotencyKey,
        String note,
        String shippingService,
        String platformVoucherCode,
        String shopVoucherCode,
        String shippingVoucherCode,
        Map<String, String> shopVoucherCodes,
        Map<String, String> notesByMerchant,
        Map<String, String> shippingServicesByMerchant) implements Command {

    public PlaceOrderCommand(String userId, String addressId, String paymentMethodId, String currency,
            ShippingAddress shippingAddressSnapshot, List<String> selectedSkuIds, String gateway) {
        this(userId, addressId, paymentMethodId, currency, shippingAddressSnapshot, selectedSkuIds,
                gateway, null, null, null, null, null, null, null, null, null);
    }

    public PlaceOrderCommand(String userId, String addressId, String paymentMethodId, String currency,
            ShippingAddress shippingAddressSnapshot, List<String> selectedSkuIds, String gateway,
            String idempotencyKey) {
        this(userId, addressId, paymentMethodId, currency, shippingAddressSnapshot, selectedSkuIds,
                gateway, idempotencyKey, null, null, null, null, null, null, null, null);
    }

    public PlaceOrderCommand(String userId, String addressId, String paymentMethodId, String currency,
            ShippingAddress shippingAddressSnapshot, List<String> selectedSkuIds, String gateway,
            String idempotencyKey, String note) {
        this(userId, addressId, paymentMethodId, currency, shippingAddressSnapshot, selectedSkuIds,
                gateway, idempotencyKey, note, null, null, null, null, null, null, null);
    }

    public PlaceOrderCommand(String userId, String addressId, String paymentMethodId, String currency,
            ShippingAddress shippingAddressSnapshot, List<String> selectedSkuIds, String gateway,
            String idempotencyKey, String note, String shippingService) {
        this(userId, addressId, paymentMethodId, currency, shippingAddressSnapshot, selectedSkuIds,
                gateway, idempotencyKey, note, shippingService, null, null, null, null, null, null);
    }
}
