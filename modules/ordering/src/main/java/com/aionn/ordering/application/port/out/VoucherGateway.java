package com.aionn.ordering.application.port.out;

import java.math.BigDecimal;
import java.util.List;


// Outbound port for voucher discount preview at order placement.
public interface VoucherGateway {

    Discount apply(String userId, String merchantId, String voucherCode, String orderId,
            BigDecimal lineSubtotal, String currency, List<String> orderCategoryIds);

    Discount preview(String userId, String merchantId, String voucherCode, String orderId,
            BigDecimal lineSubtotal, String currency, List<String> orderCategoryIds);

    VoucherInfo describe(String voucherCode);

    void release(String userId, String orderId, String reason);

    record Discount(BigDecimal amount, String currency, boolean valid, String reason,
            boolean freeShipping) {
        public Discount(BigDecimal amount, String currency, boolean valid, String reason) {
            this(amount, currency, valid, reason, false);
        }
    }

    record VoucherInfo(boolean found, String merchantId, boolean freeShipping) {
    }
}
