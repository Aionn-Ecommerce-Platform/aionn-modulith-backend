package com.aionn.contracts.port.ordering;

import java.util.List;

public interface CheckoutQuotePort {

    Quote quote(QuoteRequest request);

    record QuoteRequest(
            String userId,
            List<Line> lines,
            String currency,
            String voucherCode,
            ShippingAddress address,
            List<String> voucherCodes,
            String orderId) {

        public QuoteRequest {
            voucherCodes = voucherCodes == null ? null : List.copyOf(voucherCodes);
        }

        public QuoteRequest(String userId, List<Line> lines, String currency, String voucherCode,
                ShippingAddress address) {
            this(userId, lines, currency, voucherCode, address, null, null);
        }
    }

    record Line(String skuId, int qty) {
    }

    record ShippingAddress(
            String addressId,
            String contactName,
            String phone,
            String addressLine,
            String wardCode,
            String districtCode,
            String provinceCode,
            String countryCode) {
    }

    record Quote(
            String currency,
            long subtotalMinor,
            long shippingMinor,
            long discountMinor,
            long totalMinor,
            List<LinePrice> lines,
            List<AppliedDiscount> appliedDiscounts) {

        public Quote {
            lines = lines == null ? List.of() : List.copyOf(lines);
            appliedDiscounts = appliedDiscounts == null ? List.of() : List.copyOf(appliedDiscounts);
        }

        public Quote(String currency, long subtotalMinor, long shippingMinor,
                long discountMinor, long totalMinor, List<LinePrice> lines) {
            this(currency, subtotalMinor, shippingMinor, discountMinor, totalMinor, lines, List.of());
        }

        public Quote(String currency, long subtotalMinor, long shippingMinor,
                long discountMinor, long totalMinor) {
            this(currency, subtotalMinor, shippingMinor, discountMinor, totalMinor, List.of(), List.of());
        }
    }

    record AppliedDiscount(String code, long amountMinor, boolean freeShipping) {
    }

    record LinePrice(String skuId, long unitPriceMinor, long lineTotalMinor) {
    }
}
