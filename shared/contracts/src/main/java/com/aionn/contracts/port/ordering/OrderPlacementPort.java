package com.aionn.contracts.port.ordering;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Cross-service order placement port. Used by callers that already know the
// exact line items they want to commit (UCP agentic checkout, scheduled jobs,
// imports). Cart-driven placement stays internal to ordering.
// Address fields are flat — ordering's domain ShippingAddress value object does
// not cross the boundary; the implementation is responsible for building its own
// snapshot from the raw fields.
public interface OrderPlacementPort {

    PlacedOrder placeHeadless(PlaceCommand command);

    record PlaceCommand(
            String userId,
            List<Line> lines,
            String voucherCode,
            String paymentMethodId,
            String currency,
            ShippingAddress shippingAddress,
            String idempotencyKey,
            List<String> voucherCodes) {

        public PlaceCommand {
            voucherCodes = voucherCodes == null ? null : List.copyOf(voucherCodes);
        }

        public PlaceCommand(String userId, List<Line> lines, String voucherCode,
                String paymentMethodId, String currency, ShippingAddress shippingAddress) {
            this(userId, lines, voucherCode, paymentMethodId, currency, shippingAddress, null, null);
        }

        public PlaceCommand(String userId, List<Line> lines, String voucherCode,
                String paymentMethodId, String currency, ShippingAddress shippingAddress,
                String idempotencyKey) {
            this(userId, lines, voucherCode, paymentMethodId, currency, shippingAddress, idempotencyKey, null);
        }

        public record Line(String skuId, int qty) {
        }

        public record ShippingAddress(
                String addressId,
                String contactName,
                String phone,
                String detailAddress,
                String wardCode,
                String districtCode,
                String provinceCode,
                String countryCode) {
        }
    }

    record PlacedOrder(String orderId, long totalAmountMinor, String currency, String status,
            Map<String, BigDecimal> linePrices) {

        public PlacedOrder {
            linePrices = linePrices != null ? Collections.unmodifiableMap(new LinkedHashMap<>(linePrices)) : Map.of();
        }

        public PlacedOrder(String orderId, long totalAmountMinor, String currency, String status) {
            this(orderId, totalAmountMinor, currency, status, Map.of());
        }
    }
}
