package com.aionn.contracts.port.promotion;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

// Read-only view of a user's saved voucher wallet for trusted internal callers.
public interface UserVoucherWalletQueryPort {

    WalletPage list(String userId, List<String> statuses, int page, int limit);

    record WalletPage(List<WalletVoucher> content, long totalElements) {
    }

    record WalletVoucher(
            String code,
            String status,
            String scope,
            String type,
            BigDecimal discountAmount,
            String currency,
            BigDecimal minOrderValue,
            Instant validUntil,
            boolean usable,
            String unusableReason) {
    }
}
