package com.aionn.contracts.port.ordering;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface CartOperationsPort {

    CartSnapshot getOrCreateCart(String cartId, String userId);

    Optional<CartSnapshot> findCartById(String cartId);

    CartSnapshot saveCartItems(String cartId, String userId, Map<String, Integer> skuQuantities);

    CartSnapshot applyVoucher(String cartId, String userId, String voucherCode);

    CartSnapshot applyVoucherCodes(String cartId, String userId, List<String> voucherCodes);

    CartSnapshot clearCart(String cartId, String userId);

    void removeSkuFromCarts(java.util.Collection<String> skuIds);

    record CartSnapshot(
            String cartId,
            String userId,
            Map<String, Integer> items,
            String voucherCode,
            String shopVoucherCode,
            String shippingVoucherCode,
            Instant createdAt,
            Instant updatedAt) {

        public CartSnapshot {
            items = items == null ? Map.of() : Collections.unmodifiableMap(items);
        }

        public CartSnapshot(String cartId, String userId, Map<String, Integer> items, String voucherCode,
                Instant createdAt, Instant updatedAt) {
            this(cartId, userId, items, voucherCode, null, null, createdAt, updatedAt);
        }

        public List<String> voucherCodes() {
            List<String> codes = new ArrayList<>(3);
            if (voucherCode != null && !voucherCode.isBlank()) {
                codes.add(voucherCode);
            }
            if (shopVoucherCode != null && !shopVoucherCode.isBlank()) {
                codes.add(shopVoucherCode);
            }
            if (shippingVoucherCode != null && !shippingVoucherCode.isBlank()) {
                codes.add(shippingVoucherCode);
            }
            return List.copyOf(codes);
        }
    }
}
