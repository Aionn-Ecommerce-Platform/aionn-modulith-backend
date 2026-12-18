package com.aionn.ordering.application.policy;

import com.aionn.ordering.application.port.out.VoucherGateway;
import com.aionn.ordering.domain.exception.OrderingErrorCode;
import com.aionn.ordering.domain.exception.OrderingException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;


// Classifies free-form discount codes into the three voucher slots the ordering domain applies:
// platform discount, shop discount (single merchant per order), and free-shipping discount.
public final class VoucherSlotPolicy {

    private VoucherSlotPolicy() {
    }

    public record Slots(String platformVoucherCode, String shopVoucherCode, String shippingVoucherCode) {

        public Slots {
            platformVoucherCode = normalize(platformVoucherCode);
            shopVoucherCode = normalize(shopVoucherCode);
            shippingVoucherCode = normalize(shippingVoucherCode);
        }

        public static Slots empty() {
            return new Slots(null, null, null);
        }

        public List<String> codes() {
            List<String> codes = new ArrayList<>(3);
            if (platformVoucherCode != null) {
                codes.add(platformVoucherCode);
            }
            if (shopVoucherCode != null) {
                codes.add(shopVoucherCode);
            }
            if (shippingVoucherCode != null) {
                codes.add(shippingVoucherCode);
            }
            return List.copyOf(codes);
        }
    }

    public static Slots classify(List<String> voucherCodes,
            Function<String, VoucherGateway.VoucherInfo> lookup) {
        if (voucherCodes == null || voucherCodes.isEmpty()) {
            return Slots.empty();
        }
        String platform = null;
        String shop = null;
        String shipping = null;
        Set<String> seen = new HashSet<>();
        for (String rawCode : voucherCodes) {
            if (rawCode == null || rawCode.isBlank()) {
                continue;
            }
            String code = rawCode.trim();
            if (!seen.add(code)) {
                throw invalid("Duplicate voucher code: " + code);
            }
            VoucherGateway.VoucherInfo info = lookup.apply(code);
            if (info == null || !info.found()) {
                throw invalid("Voucher invalid: voucher-not-found");
            }
            if (info.freeShipping()) {
                if (info.merchantId() != null) {
                    throw invalid("Shop free-shipping vouchers are not supported");
                }
                if (shipping != null) {
                    throw invalid("Only one shipping voucher can be applied per order");
                }
                shipping = code;
            } else if (info.merchantId() != null) {
                if (shop != null) {
                    throw invalid("Only one shop voucher can be applied per order");
                }
                shop = code;
            } else {
                if (platform != null) {
                    throw invalid("Only one platform voucher can be applied per order");
                }
                platform = code;
            }
        }
        return new Slots(platform, shop, shipping);
    }

    private static String normalize(String code) {
        return code == null || code.isBlank() ? null : code.trim();
    }

    private static OrderingException invalid(String message) {
        return new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE, message);
    }
}
