package com.aionn.ordering.application.dto.order.command;

import com.aionn.ordering.domain.valueobject.ShippingAddress;
import com.aionn.sharedkernel.application.command.Command;

import java.util.List;

public record PlaceOrderHeadlessCommand(
        String userId,
        List<Line> lines,
        String voucherCode,
        String paymentMethodId,
        String currency,
        ShippingAddress shippingAddressSnapshot,
        String idempotencyKey,
        String note,
        String shippingService,
        List<String> voucherCodes) implements Command {

    public PlaceOrderHeadlessCommand {
        voucherCodes = voucherCodes == null ? null : List.copyOf(voucherCodes);
    }

    public PlaceOrderHeadlessCommand(String userId, List<Line> lines, String voucherCode,
            String paymentMethodId, String currency, ShippingAddress shippingAddressSnapshot) {
        this(userId, lines, voucherCode, paymentMethodId, currency, shippingAddressSnapshot, null, null, null, null);
    }

    public PlaceOrderHeadlessCommand(String userId, List<Line> lines, String voucherCode,
            String paymentMethodId, String currency, ShippingAddress shippingAddressSnapshot,
            String idempotencyKey) {
        this(userId, lines, voucherCode, paymentMethodId, currency, shippingAddressSnapshot,
                idempotencyKey, null, null, null);
    }

    public PlaceOrderHeadlessCommand(String userId, List<Line> lines, String voucherCode,
            String paymentMethodId, String currency, ShippingAddress shippingAddressSnapshot,
            String idempotencyKey, String note) {
        this(userId, lines, voucherCode, paymentMethodId, currency, shippingAddressSnapshot,
                idempotencyKey, note, null, null);
    }

    public PlaceOrderHeadlessCommand(String userId, List<Line> lines, String voucherCode,
            String paymentMethodId, String currency, ShippingAddress shippingAddressSnapshot,
            String idempotencyKey, String note, String shippingService) {
        this(userId, lines, voucherCode, paymentMethodId, currency, shippingAddressSnapshot,
                idempotencyKey, note, shippingService, null);
    }

    public record Line(String skuId, int qty) {
    }
}
