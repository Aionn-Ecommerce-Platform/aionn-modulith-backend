package com.aionn.contracts.port.promotion;

import java.math.BigDecimal;
import java.util.List;

public interface VoucherApplyPort {

    Discount apply(String userId, String merchantId, String voucherCode, String orderId,
            BigDecimal lineSubtotal, String currency, List<String> orderCategoryIds);

    Discount preview(String userId, String merchantId, String voucherCode, String orderId,
            BigDecimal lineSubtotal, String currency, List<String> orderCategoryIds);

    VoucherInfo describe(String voucherCode);

    void release(String userId, String orderId, String reason);

    record Discount(BigDecimal amount, String currency, boolean applied, String reason,
            boolean freeShipping) {
        public Discount(BigDecimal amount, String currency, boolean applied, String reason) {
            this(amount, currency, applied, reason, false);
        }
    }

    record VoucherInfo(boolean found, String merchantId, boolean freeShipping) {
    }
}
