package com.aionn.promotion.infrastructure.integration;

import com.aionn.contracts.port.promotion.UserVoucherWalletQueryPort;
import com.aionn.promotion.application.dto.voucher.result.UserVoucherPageResult;
import com.aionn.promotion.application.dto.voucher.result.UserVoucherResult;
import com.aionn.promotion.application.port.in.voucher.ListMyVouchersInputPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserVoucherWalletAdapterTest {

    @Mock
    private ListMyVouchersInputPort listMyVouchersInputPort;

    @Test
    void mapsWalletVouchersAndNormalizesPagingAndStatuses() {
        Instant validUntil = Instant.parse("2026-12-31T00:00:00Z");
        UserVoucherResult result = new UserVoucherResult(
                "uv-1", "SAVE10", "user-1", "CLAIMED", null, null, null,
                Instant.parse("2026-10-01T00:00:00Z"), null, null, null, null, null,
                new BigDecimal("10000"), "VND", "PLATFORM", "ORDER_DISCOUNT", null,
                validUntil, new BigDecimal("50000"), 10, 1, true, null);
        when(listMyVouchersInputPort.executePaged("user-1", List.of("CLAIMED"), 0, 50))
                .thenReturn(new UserVoucherPageResult(List.of(result), 1L));
        UserVoucherWalletAdapter adapter = new UserVoucherWalletAdapter(listMyVouchersInputPort);

        UserVoucherWalletQueryPort.WalletPage page = adapter.list(
                "user-1", List.of(" claimed ", "UNKNOWN"), -2, 500);

        assertThat(page.totalElements()).isEqualTo(1L);
        assertThat(page.content()).hasSize(1);
        UserVoucherWalletQueryPort.WalletVoucher voucher = page.content().get(0);
        assertThat(voucher.code()).isEqualTo("SAVE10");
        assertThat(voucher.discountAmount()).isEqualByComparingTo("10000");
        assertThat(voucher.currency()).isEqualTo("VND");
        assertThat(voucher.scope()).isEqualTo("PLATFORM");
        assertThat(voucher.type()).isEqualTo("ORDER_DISCOUNT");
        assertThat(voucher.minOrderValue()).isEqualByComparingTo("50000");
        assertThat(voucher.validUntil()).isEqualTo(validUntil);
        assertThat(voucher.usable()).isTrue();
        assertThat(voucher.unusableReason()).isNull();
        verify(listMyVouchersInputPort).executePaged("user-1", List.of("CLAIMED"), 0, 50);
    }

    @Test
    void returnsEmptyPageWhenOnlyUnsupportedStatusesAreRequested() {
        UserVoucherWalletAdapter adapter = new UserVoucherWalletAdapter(listMyVouchersInputPort);

        UserVoucherWalletQueryPort.WalletPage page = adapter.list(
                "user-1", List.of("UNKNOWN"), 0, 20);

        assertThat(page.content()).isEmpty();
        assertThat(page.totalElements()).isZero();
        verifyNoInteractions(listMyVouchersInputPort);
    }

    @Test
    void returnsEmptyPageForBlankUserWithoutQuerying() {
        UserVoucherWalletAdapter adapter = new UserVoucherWalletAdapter(listMyVouchersInputPort);

        UserVoucherWalletQueryPort.WalletPage page = adapter.list(" ", null, 0, 20);

        assertThat(page.content()).isEmpty();
        assertThat(page.totalElements()).isZero();
        verifyNoInteractions(listMyVouchersInputPort);
    }
}
