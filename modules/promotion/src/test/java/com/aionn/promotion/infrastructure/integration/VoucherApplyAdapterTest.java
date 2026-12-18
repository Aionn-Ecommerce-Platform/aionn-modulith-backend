package com.aionn.promotion.infrastructure.integration;

import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import com.aionn.promotion.application.port.out.PromotionCampaignPersistencePort;
import com.aionn.promotion.application.port.out.UserVoucherPersistencePort;
import com.aionn.promotion.application.port.out.VoucherPersistencePort;
import com.aionn.promotion.application.policy.VoucherReservationPolicy;
import com.aionn.promotion.domain.model.UserVoucher;
import com.aionn.promotion.domain.model.Voucher;
import com.aionn.promotion.domain.model.PromotionCampaign;
import com.aionn.promotion.domain.valueobject.CampaignType;
import com.aionn.promotion.domain.valueobject.PromotionCondition;
import com.aionn.promotion.domain.valueobject.UserVoucherStatus;
import com.aionn.sharedkernel.domain.vo.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

class VoucherApplyAdapterTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-08-01T00:00:00Z"), ZoneOffset.UTC);

    private final VoucherPersistencePort voucherPersistencePort = mock(VoucherPersistencePort.class);
    private final UserVoucherPersistencePort userVoucherPersistencePort = mock(UserVoucherPersistencePort.class);
    private final PromotionCampaignPersistencePort promotionCampaignPersistencePort = mock(PromotionCampaignPersistencePort.class);
    private final VoucherReservationPolicy reservationPolicy = mock(VoucherReservationPolicy.class);
    private final VoucherApplyAdapter adapter = new VoucherApplyAdapter(
            voucherPersistencePort, userVoucherPersistencePort, promotionCampaignPersistencePort, reservationPolicy, CLOCK);

    {
        when(reservationPolicy.expiresFrom(any()))
                .thenReturn(CLOCK.instant().plusSeconds(900));
    }

    @Test
    void applyCommitsOneSlotAndReleaseRestoresCapacity() {
        Voucher voucher = Voucher.issueForShop("SAVE10", "merchant-1", Money.of(BigDecimal.TEN, "VND"),
                1, CLOCK.instant().minusSeconds(60), CLOCK.instant().plusSeconds(3600), CLOCK);
        when(voucherPersistencePort.lockByCode("SAVE10")).thenReturn(Optional.of(voucher));
        when(voucherPersistencePort.findByCode("SAVE10")).thenReturn(Optional.of(voucher));
        when(userVoucherPersistencePort.findByUserAndCodeForUpdate("user-1", "SAVE10")).thenReturn(Optional.empty());
        when(userVoucherPersistencePort.save(any(UserVoucher.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var discount = adapter.apply("user-1", "merchant-1", "SAVE10", "order-1",
                BigDecimal.valueOf(100), "VND", List.of());

        assertThat(discount.applied()).isTrue();
        assertThat(voucher.getReservedCount()).isZero();
        assertThat(voucher.getUsedCount()).isEqualTo(1);
        var captor = ArgumentCaptor.forClass(UserVoucher.class);
        verify(userVoucherPersistencePort, Mockito.atLeastOnce()).save(captor.capture());
        UserVoucher applied = captor.getAllValues().get(captor.getAllValues().size() - 1);
        assertThat(applied.getStatus()).isEqualTo(UserVoucherStatus.APPLIED);

        when(userVoucherPersistencePort.findAllByReservedOrderIdForUpdate("order-1")).thenReturn(List.of(applied));
        adapter.release("user-1", "order-1", "placement-failed");

        assertThat(voucher.getUsedCount()).isZero();
        assertThat(voucher.remainingUses()).isEqualTo(1);
        assertThat(applied.getStatus()).isEqualTo(UserVoucherStatus.RELEASED);
    }

    @Test
    void categoryRestrictedCampaignAcceptsMatchingOrderCategories() {
        Voucher voucher = Voucher.issue("CATEGORY10", "campaign-1", Money.of(BigDecimal.TEN, "VND"),
                2, CLOCK.instant().minusSeconds(60), CLOCK.instant().plusSeconds(3600), CLOCK);
        PromotionCampaign campaign = runningCampaign(List.of("category-1"));
        when(voucherPersistencePort.lockByCode("CATEGORY10")).thenReturn(Optional.of(voucher));
        when(promotionCampaignPersistencePort.findByIdForUpdate("campaign-1")).thenReturn(Optional.of(campaign));
        when(userVoucherPersistencePort.findByUserAndCodeForUpdate("user-1", "CATEGORY10")).thenReturn(Optional.empty());
        when(userVoucherPersistencePort.save(any(UserVoucher.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var discount = adapter.apply("user-1", "merchant-1", "CATEGORY10", "order-1",
                BigDecimal.valueOf(100), "VND", List.of("category-1", "category-2"));

        assertThat(discount.applied()).isTrue();
    }

    @Test
    void categoryRestrictedCampaignRejectsNonMatchingOrderCategories() {
        Voucher voucher = Voucher.issue("CATEGORY10", "campaign-1", Money.of(BigDecimal.TEN, "VND"),
                2, CLOCK.instant().minusSeconds(60), CLOCK.instant().plusSeconds(3600), CLOCK);
        when(voucherPersistencePort.lockByCode("CATEGORY10")).thenReturn(Optional.of(voucher));
        when(promotionCampaignPersistencePort.findByIdForUpdate("campaign-1")).thenReturn(Optional.of(runningCampaign(List.of("category-1"))));

        var discount = adapter.apply("user-1", "merchant-1", "CATEGORY10", "order-1",
                BigDecimal.valueOf(100), "VND", List.of("other-category"));

        assertThat(discount.applied()).isFalse();
        assertThat(discount.reason()).isEqualTo("campaign-condition-not-met");
    }

    @Test
    void replayReturnsStoredDiscountAfterCampaignHasEnded() {
        Voucher voucher = Voucher.issue("CATEGORY10", "campaign-1", Money.of(BigDecimal.TEN, "VND"),
                2, CLOCK.instant().minusSeconds(3600), CLOCK.instant().minusSeconds(60), CLOCK);
        UserVoucher applied = UserVoucher.claim("uv-1", "CATEGORY10", "user-1", CLOCK);
        applied.reserve("order-1", CLOCK.instant().plusSeconds(900), CLOCK);
        applied.apply(Money.of(BigDecimal.TEN, "VND"), CLOCK);
        when(voucherPersistencePort.lockByCode("CATEGORY10")).thenReturn(Optional.of(voucher));
        when(userVoucherPersistencePort.findByUserAndCodeForUpdate("user-1", "CATEGORY10")).thenReturn(Optional.of(applied));

        var discount = adapter.apply("user-1", "merchant-1", "CATEGORY10", "order-1",
                BigDecimal.valueOf(100), "VND", List.of("category-1"));

        assertThat(discount.applied()).isTrue();
        assertThat(discount.amount()).isEqualByComparingTo(BigDecimal.TEN);
        verify(promotionCampaignPersistencePort, never()).findByIdForUpdate(any());
    }

    @Test
    void previewComputesDiscountWithoutMutatingVoucherOrUserVoucher() {
        Voucher voucher = Voucher.issueForShop("SAVE10", "merchant-1", Money.of(BigDecimal.TEN, "VND"),
                5, CLOCK.instant().minusSeconds(60), CLOCK.instant().plusSeconds(3600), CLOCK);
        when(voucherPersistencePort.findByCode("SAVE10")).thenReturn(Optional.of(voucher));
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "SAVE10")).thenReturn(Optional.empty());

        var discount = adapter.preview("user-1", "merchant-1", "SAVE10", null,
                BigDecimal.valueOf(100), "VND", List.of());

        assertThat(discount.applied()).isTrue();
        assertThat(discount.amount()).isEqualByComparingTo(BigDecimal.TEN);
        assertThat(discount.freeShipping()).isFalse();
        assertThat(voucher.getUsedCount()).isZero();
        assertThat(voucher.getReservedCount()).isZero();
        verify(voucherPersistencePort, never()).save(any());
        verify(userVoucherPersistencePort, never()).save(any());
    }

    @Test
    void previewCapsGoodsDiscountAtSubtotalAndHandlesFreeShippingAndWrongShop() {
        Voucher goods = Voucher.issue("BIG", null, Money.of(BigDecimal.valueOf(50), "VND"),
                5, CLOCK.instant().minusSeconds(60), CLOCK.instant().plusSeconds(3600), CLOCK);
        Voucher shipping = Voucher.issue("SHIP30", "campaign-fs",
                com.aionn.promotion.domain.valueobject.VoucherType.FREE_SHIPPING,
                Money.of(BigDecimal.valueOf(30000), "VND"), 5,
                CLOCK.instant().minusSeconds(60), CLOCK.instant().plusSeconds(3600), CLOCK);
        Voucher shop = Voucher.issueForShop("SHOP20", "merchant-1", Money.of(BigDecimal.valueOf(20), "VND"),
                5, CLOCK.instant().minusSeconds(60), CLOCK.instant().plusSeconds(3600), CLOCK);
        when(voucherPersistencePort.findByCode("BIG")).thenReturn(Optional.of(goods));
        when(voucherPersistencePort.findByCode("SHIP30")).thenReturn(Optional.of(shipping));
        when(voucherPersistencePort.findByCode("SHOP20")).thenReturn(Optional.of(shop));
        when(voucherPersistencePort.findByCode("UNKNOWN")).thenReturn(Optional.empty());
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "BIG")).thenReturn(Optional.empty());
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "SHIP30")).thenReturn(Optional.empty());
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "SHOP20")).thenReturn(Optional.empty());

        var capped = adapter.preview("user-1", "merchant-1", "BIG", null,
                BigDecimal.valueOf(30), "VND", List.of());
        assertThat(capped.applied()).isTrue();
        assertThat(capped.amount()).isEqualByComparingTo(BigDecimal.valueOf(30));

        var freeShipping = adapter.preview("user-1", "merchant-1", "SHIP30", null,
                BigDecimal.valueOf(100), "VND", List.of());
        assertThat(freeShipping.applied()).isTrue();
        assertThat(freeShipping.freeShipping()).isTrue();
        assertThat(freeShipping.amount()).isEqualByComparingTo(BigDecimal.valueOf(30000));

        var wrongShop = adapter.preview("user-1", "merchant-2", "SHOP20", null,
                BigDecimal.valueOf(100), "VND", List.of());
        assertThat(wrongShop.applied()).isFalse();
        assertThat(wrongShop.reason()).isEqualTo("voucher-wrong-shop");

        var unknown = adapter.preview("user-1", "merchant-1", "UNKNOWN", null,
                BigDecimal.valueOf(100), "VND", List.of());
        assertThat(unknown.applied()).isFalse();
        assertThat(unknown.reason()).isEqualTo("voucher-not-found");
    }

    @Test
    void previewReplaysAppliedVoucherOnlyForItsOrderAndRejectsAlreadyUsed() {
        Voucher voucher = Voucher.issue("SAVE10", null, Money.of(BigDecimal.TEN, "VND"),
                2, CLOCK.instant().minusSeconds(3600), CLOCK.instant().plusSeconds(3600), CLOCK);
        UserVoucher applied = UserVoucher.claim("uv-1", "SAVE10", "user-1", CLOCK);
        applied.reserve("order-1", CLOCK.instant().plusSeconds(900), CLOCK);
        applied.apply(Money.of(BigDecimal.TEN, "VND"), CLOCK);
        when(voucherPersistencePort.findByCode("SAVE10")).thenReturn(Optional.of(voucher));
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "SAVE10")).thenReturn(Optional.of(applied));

        var replay = adapter.preview("user-1", "merchant-1", "SAVE10", "order-1",
                BigDecimal.valueOf(100), "VND", List.of());
        assertThat(replay.applied()).isTrue();
        assertThat(replay.amount()).isEqualByComparingTo(BigDecimal.TEN);

        var otherOrder = adapter.preview("user-1", "merchant-1", "SAVE10", "order-2",
                BigDecimal.valueOf(100), "VND", List.of());
        assertThat(otherOrder.applied()).isFalse();
        assertThat(otherOrder.reason()).isEqualTo("voucher-already-used");
    }

    @Test
    void describeClassifiesPlatformShopAndFreeShippingVouchers() {
        Voucher platform = Voucher.issue("PLAT10", null, Money.of(BigDecimal.TEN, "VND"),
                5, CLOCK.instant().minusSeconds(60), CLOCK.instant().plusSeconds(3600), CLOCK);
        Voucher shop = Voucher.issueForShop("SHOP20", "merchant-1", Money.of(BigDecimal.valueOf(20), "VND"),
                5, CLOCK.instant().minusSeconds(60), CLOCK.instant().plusSeconds(3600), CLOCK);
        Voucher shipping = Voucher.issue("SHIP30", "campaign-fs",
                com.aionn.promotion.domain.valueobject.VoucherType.FREE_SHIPPING,
                Money.of(BigDecimal.valueOf(30000), "VND"), 5,
                CLOCK.instant().minusSeconds(60), CLOCK.instant().plusSeconds(3600), CLOCK);
        when(voucherPersistencePort.findByCode("PLAT10")).thenReturn(Optional.of(platform));
        when(voucherPersistencePort.findByCode("SHOP20")).thenReturn(Optional.of(shop));
        when(voucherPersistencePort.findByCode("SHIP30")).thenReturn(Optional.of(shipping));
        when(voucherPersistencePort.findByCode("UNKNOWN")).thenReturn(Optional.empty());

        var platformInfo = adapter.describe("PLAT10");
        assertThat(platformInfo.found()).isTrue();
        assertThat(platformInfo.merchantId()).isNull();
        assertThat(platformInfo.freeShipping()).isFalse();

        var shopInfo = adapter.describe("SHOP20");
        assertThat(shopInfo.found()).isTrue();
        assertThat(shopInfo.merchantId()).isEqualTo("merchant-1");
        assertThat(shopInfo.freeShipping()).isFalse();

        var shippingInfo = adapter.describe("SHIP30");
        assertThat(shippingInfo.found()).isTrue();
        assertThat(shippingInfo.merchantId()).isNull();
        assertThat(shippingInfo.freeShipping()).isTrue();

        assertThat(adapter.describe("UNKNOWN").found()).isFalse();
        assertThat(adapter.describe("  ").found()).isFalse();
    }

    private static PromotionCampaign runningCampaign(List<String> categoryIds) {
        PromotionCampaign campaign = PromotionCampaign.create(
                "campaign-1", "Category campaign", CampaignType.DISCOUNT,
                Money.of(BigDecimal.valueOf(1_000), "VND"),
                CLOCK.instant().minusSeconds(60), CLOCK.instant().plusSeconds(3600), "admin-1", CLOCK);
        campaign.configureCondition(new PromotionCondition(BigDecimal.ZERO, categoryIds, null, null), CLOCK);
        campaign.activate(CLOCK);
        campaign.pullEvents();
        return campaign;
    }
}

