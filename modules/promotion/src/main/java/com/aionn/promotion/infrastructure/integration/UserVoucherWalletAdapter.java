package com.aionn.promotion.infrastructure.integration;

import com.aionn.contracts.port.promotion.UserVoucherWalletQueryPort;
import com.aionn.promotion.application.dto.voucher.result.UserVoucherPageResult;
import com.aionn.promotion.application.dto.voucher.result.UserVoucherResult;
import com.aionn.promotion.application.port.in.voucher.ListMyVouchersInputPort;
import com.aionn.promotion.domain.valueobject.UserVoucherStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class UserVoucherWalletAdapter implements UserVoucherWalletQueryPort {

    private static final int MAX_LIMIT = 50;
    private static final Set<String> ALLOWED_STATUSES = Arrays.stream(UserVoucherStatus.values())
            .map(Enum::name)
            .collect(Collectors.toUnmodifiableSet());

    private final ListMyVouchersInputPort listMyVouchersInputPort;

    @Override
    @Transactional(readOnly = true)
    public WalletPage list(String userId, List<String> statuses, int page, int limit) {
        if (userId == null || userId.isBlank()) {
            return new WalletPage(List.of(), 0L);
        }
        int safePage = Math.max(0, page);
        int safeLimit = Math.min(Math.max(1, limit), MAX_LIMIT);
        List<String> normalizedStatuses = normalizeStatuses(statuses);
        if (statuses != null && !statuses.isEmpty() && normalizedStatuses.isEmpty()) {
            return new WalletPage(List.of(), 0L);
        }
        UserVoucherPageResult result = listMyVouchersInputPort.executePaged(
                userId, normalizedStatuses, safePage, safeLimit);
        List<WalletVoucher> content = result.content() == null ? List.of()
                : result.content().stream().map(UserVoucherWalletAdapter::toView).toList();
        return new WalletPage(content, result.totalElements());
    }

    private static List<String> normalizeStatuses(List<String> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return List.of();
        }
        return statuses.stream()
                .filter(status -> status != null && !status.isBlank())
                .map(status -> status.trim().toUpperCase(Locale.ROOT))
                .filter(ALLOWED_STATUSES::contains)
                .distinct()
                .toList();
    }

    private static WalletVoucher toView(UserVoucherResult result) {
        return new WalletVoucher(
                result.voucherCode(),
                result.status(),
                result.voucherScope(),
                result.voucherType(),
                result.voucherDiscountAmount(),
                result.voucherCurrency(),
                result.minOrderValue(),
                result.voucherValidUntil(),
                result.usable(),
                result.unusableReason());
    }
}
