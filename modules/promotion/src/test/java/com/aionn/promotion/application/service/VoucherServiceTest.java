package com.aionn.promotion.application.service;

import org.mockito.Mockito;

import com.aionn.promotion.application.dto.voucher.command.VoucherCommands;
import com.aionn.promotion.application.dto.voucher.result.UserVoucherResult;
import com.aionn.promotion.application.mapper.UserVoucherResultMapper;
import com.aionn.promotion.application.policy.PromotionLimitPolicy;
import com.aionn.promotion.application.policy.VoucherReservationPolicy;
import com.aionn.promotion.application.port.out.PromotionCampaignPersistencePort;
import com.aionn.promotion.application.port.out.UserVoucherPersistencePort;
import com.aionn.promotion.application.port.out.VoucherPersistencePort;
import com.aionn.promotion.domain.exception.PromotionErrorCode;
import com.aionn.promotion.domain.exception.PromotionException;
import com.aionn.promotion.domain.model.PromotionCampaign;
import com.aionn.promotion.domain.model.UserVoucher;
import com.aionn.promotion.domain.model.Voucher;
import com.aionn.promotion.domain.valueobject.CampaignType;
import com.aionn.promotion.domain.valueobject.PromotionCondition;
import com.aionn.promotion.domain.valueobject.UserVoucherStatus;
import com.aionn.promotion.domain.valueobject.VoucherType;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.domain.vo.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import org.mockito.junit.jupiter.MockitoSettings;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VoucherServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-01T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private VoucherPersistencePort voucherPersistencePort;
    @Mock
    private UserVoucherPersistencePort userVoucherPersistencePort;
    @Mock
    private PromotionCampaignPersistencePort promotionCampaignPersistencePort;
    @Mock
    private UserVoucherResultMapper mapper;
    @Mock
    private EventPublisher eventPublisher;
    @Mock
    private VoucherReservationPolicy reservationPolicy;
    @Mock
    private PromotionLimitPolicy limitPolicy;

    private VoucherService service() {
        when(reservationPolicy.expiresFrom(any())).thenReturn(NOW.plusSeconds(900));
        when(limitPolicy.voucherClaimsPerUserPerDay()).thenReturn(20);
        when(limitPolicy.activeVouchersPerUser()).thenReturn(50);
        return new VoucherService(voucherPersistencePort, userVoucherPersistencePort, promotionCampaignPersistencePort,
                mapper, eventPublisher, reservationPolicy, limitPolicy, CLOCK);
    }

    @Test
    void pageMineReturnsPagedUserVouchers() {
        when(userVoucherPersistencePort.searchByUser("user-1", List.of("UNUSED"), 0, 10))
                .thenReturn(List.of());
        when(userVoucherPersistencePort.countSearchByUser("user-1", List.of("UNUSED")))
                .thenReturn(0L);

        var page = service().pageMine("user-1", List.of("UNUSED"), 0, 10);

        assertEquals(0L, page.totalElements());
        assertEquals(List.of(), page.content());
    }

    private static Voucher platformVoucher(String campaignId) {
        return Voucher.issue("V-1", campaignId, Money.of(new BigDecimal("50000"), "VND"),
                100, NOW.minusSeconds(60), NOW.plusSeconds(86400), CLOCK);
    }

    private static Voucher reservedVoucher(String campaignId) {
        Voucher voucher = platformVoucher(campaignId);
        voucher.reserveSlot(CLOCK);
        return voucher;
    }

    private static PromotionCampaign runningCampaign(PromotionCondition condition) {
        PromotionCampaign campaign = PromotionCampaign.create("camp-1", "Summer",
                CampaignType.DISCOUNT, Money.of(new BigDecimal("1000000"), "VND"),
                NOW.minusSeconds(60), NOW.plusSeconds(86400), "admin-1", CLOCK);
        campaign.activate(CLOCK);
        if (condition != null) {
            campaign.configureCondition(condition, CLOCK);
        }
        campaign.pullEvents();
        return campaign;
    }

    private static UserVoucher claimed() {
        return UserVoucher.claim("uv-1", "V-1", "user-1", CLOCK);
    }

    private static UserVoucher reserved(String orderId) {
        UserVoucher uv = claimed();
        uv.reserve(orderId, NOW.plusSeconds(900), CLOCK);
        uv.pullEvents();
        return uv;
    }

    private static UserVoucher applied(String orderId, Money amount) {
        UserVoucher uv = reserved(orderId);
        uv.apply(amount, CLOCK);
        uv.pullEvents();
        return uv;
    }

    private void mapperEchoes() {
        when(mapper.toResult(any(UserVoucher.class))).thenAnswer(invocation -> {
            UserVoucher uv = invocation.getArgument(0);
            return new UserVoucherResult(uv.getUserVoucherId(), uv.getVoucherCode(), uv.getUserId(),
                    uv.getStatus().name(), uv.getReservedOrderId(),
                    uv.getAppliedAmount() == null ? null : uv.getAppliedAmount().amount(),
                    uv.getAppliedAmount() == null ? null : uv.getAppliedAmount().currency(),
                    uv.getClaimedAt(), uv.getReservedAt(), uv.getReservedExpiresAt(),
                    uv.getAppliedAt(), uv.getReleasedAt(), uv.getUpdatedAt(),
                    null, null, null, null, null, null, null, 0, 0, false, null);
        });
    }

    @Test
    void claimCreatesUserVoucherAndEnrichesResult() {
        mapperEchoes();
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(platformVoucher("camp-1")));
        when(voucherPersistencePort.findByCode("V-1")).thenReturn(Optional.of(platformVoucher("camp-1")));
        when(promotionCampaignPersistencePort.findById("camp-1")).thenReturn(Optional.of(
                runningCampaign(new PromotionCondition(new BigDecimal("100000"), List.of(), null, null))));
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "V-1")).thenReturn(Optional.empty());
        when(userVoucherPersistencePort.save(any(UserVoucher.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserVoucherResult result = service().claim(new VoucherCommands.ClaimVoucher("user-1", "V-1"));

        assertThat(result.status()).isEqualTo(UserVoucherStatus.CLAIMED.name());
        assertThat(result.voucherDiscountAmount()).isEqualByComparingTo("50000");
        assertThat(result.voucherCurrency()).isEqualTo("VND");
        assertThat(result.voucherScope()).isEqualTo("PLATFORM");
        assertThat(result.voucherType()).isEqualTo("ORDER_DISCOUNT");
        assertThat(result.minOrderValue()).isEqualByComparingTo("100000");
        verify(voucherPersistencePort).save(any(Voucher.class));
        verify(userVoucherPersistencePort).lockUserClaim("user-1");
    }

    @Test
    void claimReportsHigherOfVoucherAndCampaignMinimums() {
        mapperEchoes();
        Voucher voucher = Voucher.issue("V-1", "camp-1", VoucherType.ORDER_DISCOUNT,
                Money.of(new BigDecimal("50000"), "VND"), new BigDecimal("100000"), 100,
                NOW.minusSeconds(60), NOW.plusSeconds(86400), CLOCK);
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(voucher));
        when(voucherPersistencePort.findByCode("V-1")).thenReturn(Optional.of(voucher));
        when(promotionCampaignPersistencePort.findById("camp-1")).thenReturn(Optional.of(
                runningCampaign(new PromotionCondition(new BigDecimal("200000"), List.of(), null, null))));
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "V-1")).thenReturn(Optional.empty());
        when(userVoucherPersistencePort.save(any(UserVoucher.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserVoucherResult result = service().claim(new VoucherCommands.ClaimVoucher("user-1", "V-1"));

        assertThat(result.minOrderValue()).isEqualByComparingTo("200000");
    }

    @Test
    void claimRejectsUnknownVoucher() {
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.empty());

        VoucherService service = service();
        VoucherCommands.ClaimVoucher command = new VoucherCommands.ClaimVoucher("user-1", "V-1");

        assertThatThrownBy(() -> service.claim(command))
                .isInstanceOf(PromotionException.class)
                .hasFieldOrPropertyWithValue("errorCode",
                        PromotionErrorCode.VOUCHER_NOT_FOUND.getCode());
    }

    @Test
    void claimRejectsWhenDailyClaimLimitReached() {
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(platformVoucher(null)));
        when(userVoucherPersistencePort.countByUserClaimedSince(eq("user-1"), any())).thenReturn(20L);

        VoucherService service = service();
        VoucherCommands.ClaimVoucher command = new VoucherCommands.ClaimVoucher("user-1", "V-1");

        assertThatThrownBy(() -> service.claim(command))
                .isInstanceOf(PromotionException.class)
                .hasFieldOrPropertyWithValue("errorCode",
                        PromotionErrorCode.USER_VOUCHER_DAILY_LIMIT_REACHED.getCode());
    }

    @Test
    void claimRejectsWhenActiveVoucherWalletIsFull() {
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(platformVoucher(null)));
        when(userVoucherPersistencePort.countByUserClaimedSince(eq("user-1"), any())).thenReturn(0L);
        when(userVoucherPersistencePort.countActiveByUser(eq("user-1"), any())).thenReturn(50L);

        VoucherService service = service();
        VoucherCommands.ClaimVoucher command = new VoucherCommands.ClaimVoucher("user-1", "V-1");

        assertThatThrownBy(() -> service.claim(command))
                .isInstanceOf(PromotionException.class)
                .hasFieldOrPropertyWithValue("errorCode",
                        PromotionErrorCode.USER_VOUCHER_WALLET_LIMIT_REACHED.getCode());
    }

    @Test
    void claimRejectsSecondClaimBySameUser() {
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(platformVoucher(null)));
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "V-1"))
                .thenReturn(Optional.of(claimed()));

        VoucherService service = service();
        VoucherCommands.ClaimVoucher command = new VoucherCommands.ClaimVoucher("user-1", "V-1");

        assertThatThrownBy(() -> service.claim(command))
                .isInstanceOf(PromotionException.class)
                .hasFieldOrPropertyWithValue("errorCode",
                        PromotionErrorCode.USER_VOUCHER_ALREADY_CLAIMED.getCode());
    }

    @Test
    void claimRejectsMissingCampaign() {
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(platformVoucher("camp-1")));
        when(promotionCampaignPersistencePort.findById("camp-1")).thenReturn(Optional.empty());

        VoucherService service = service();
        VoucherCommands.ClaimVoucher command = new VoucherCommands.ClaimVoucher("user-1", "V-1");

        assertThatThrownBy(() -> service.claim(command))
                .isInstanceOf(PromotionException.class)
                .hasFieldOrPropertyWithValue("errorCode",
                        PromotionErrorCode.CAMPAIGN_NOT_FOUND.getCode());
    }

    @Test
    void reserveUsesDefaultTtlWhenNotProvided() {
        mapperEchoes();
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(platformVoucher(null)));
        when(voucherPersistencePort.findByCode("V-1")).thenReturn(Optional.of(platformVoucher(null)));
        when(userVoucherPersistencePort.findByUserAndCodeForUpdate("user-1", "V-1")).thenReturn(Optional.of(claimed()));
        when(userVoucherPersistencePort.save(any(UserVoucher.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserVoucherResult result = service().reserve(new VoucherCommands.ReserveVoucher(
                "user-1", "V-1", "order-1", new BigDecimal("200000"), "VND", null, null));

        assertThat(result.status()).isEqualTo(UserVoucherStatus.RESERVED.name());
        assertThat(result.reservedExpiresAt()).isEqualTo(NOW.plusSeconds(900));
    }

    @Test
    void reserveIsIdempotentForTheSameOrder() {
        mapperEchoes();
        Voucher voucher = reservedVoucher(null);
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(voucher));
        when(userVoucherPersistencePort.findByUserAndCodeForUpdate("user-1", "V-1"))
                .thenReturn(Optional.of(reserved("order-1")));

        UserVoucherResult result = service().reserve(new VoucherCommands.ReserveVoucher(
                "user-1", "V-1", "order-1", new BigDecimal("200000"), "VND", null, null));

        assertThat(result.status()).isEqualTo(UserVoucherStatus.RESERVED.name());
        assertThat(voucher.getReservedCount()).isEqualTo(1);
        verify(voucherPersistencePort, never()).save(any(Voucher.class));
    }

    @Test
    void reserveRejectsWhenCampaignConditionFails() {
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(platformVoucher("camp-1")));
        when(promotionCampaignPersistencePort.findById("camp-1")).thenReturn(Optional.of(
                runningCampaign(new PromotionCondition(new BigDecimal("500000"), List.of(), null, null))));

        VoucherService service = service();
        VoucherCommands.ReserveVoucher command = new VoucherCommands.ReserveVoucher(
                "user-1", "V-1", "order-1", new BigDecimal("1000"), "VND", null, null);

        assertThatThrownBy(() -> service.reserve(command))
                .isInstanceOf(PromotionException.class)
                .hasFieldOrPropertyWithValue("errorCode",
                        PromotionErrorCode.CONDITION_NOT_MET.getCode());
    }

    @Test
    void reserveRejectsWhenOrderIsBelowShopVoucherMinimum() {
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(
                Voucher.issueForShop("V-1", "mer-1", VoucherType.ORDER_DISCOUNT,
                        Money.of(new BigDecimal("30000"), "VND"), new BigDecimal("199000"), 100,
                        NOW.minusSeconds(60), NOW.plusSeconds(86400), CLOCK)));
        when(userVoucherPersistencePort.findByUserAndCodeForUpdate("user-1", "V-1"))
                .thenReturn(Optional.of(claimed()));

        VoucherService service = service();
        VoucherCommands.ReserveVoucher command = new VoucherCommands.ReserveVoucher(
                "user-1", "V-1", "order-1", new BigDecimal("150000"), "VND", null, null);

        assertThatThrownBy(() -> service.reserve(command))
                .isInstanceOf(PromotionException.class)
                .hasFieldOrPropertyWithValue("errorCode",
                        PromotionErrorCode.CONDITION_NOT_MET.getCode());
    }

    @Test
    void reserveRejectsWhenUserHasNotClaimed() {
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(platformVoucher(null)));
        when(userVoucherPersistencePort.findByUserAndCodeForUpdate("user-1", "V-1")).thenReturn(Optional.empty());

        VoucherService service = service();
        VoucherCommands.ReserveVoucher command = new VoucherCommands.ReserveVoucher(
                "user-1", "V-1", "order-1", new BigDecimal("1000"), "VND", null, null);

        assertThatThrownBy(() -> service.reserve(command))
                .isInstanceOf(PromotionException.class)
                .hasFieldOrPropertyWithValue("errorCode",
                        PromotionErrorCode.USER_VOUCHER_NOT_FOUND.getCode());
    }

    @Test
    void applyConsumesCampaignBudget() {
        mapperEchoes();
        PromotionCampaign campaign = runningCampaign(null);
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(reservedVoucher("camp-1")));
        when(voucherPersistencePort.findByCode("V-1")).thenReturn(Optional.of(platformVoucher("camp-1")));
        when(promotionCampaignPersistencePort.findByIdForUpdate("camp-1")).thenReturn(Optional.of(campaign));
        when(userVoucherPersistencePort.findByUserAndCodeForUpdate("user-1", "V-1"))
                .thenReturn(Optional.of(reserved("order-1")));
        when(userVoucherPersistencePort.save(any(UserVoucher.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserVoucherResult result = service().apply(new VoucherCommands.ApplyVoucher(
                "user-1", "V-1", "order-1", new BigDecimal("50000"), "VND"));

        assertThat(result.status()).isEqualTo(UserVoucherStatus.APPLIED.name());
        assertThat(campaign.getBudgetRemaining().amount()).isEqualByComparingTo("950000");
        verify(promotionCampaignPersistencePort).save(campaign);
    }

    @Test
    void applyFallsBackToVoucherCurrency() {
        mapperEchoes();
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(reservedVoucher(null)));
        when(voucherPersistencePort.findByCode("V-1")).thenReturn(Optional.of(platformVoucher(null)));
        when(userVoucherPersistencePort.findByUserAndCodeForUpdate("user-1", "V-1"))
                .thenReturn(Optional.of(reserved("order-1")));
        when(userVoucherPersistencePort.save(any(UserVoucher.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserVoucherResult result = service().apply(new VoucherCommands.ApplyVoucher(
                "user-1", "V-1", "order-1", new BigDecimal("50000"), null));

        assertThat(result.currency()).isEqualTo("VND");
    }

    @Test
    void applyRejectsWhenReservedByAnotherOrder() {
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(reservedVoucher(null)));
        when(userVoucherPersistencePort.findByUserAndCodeForUpdate("user-1", "V-1"))
                .thenReturn(Optional.of(reserved("order-other")));

        VoucherService service = service();
        VoucherCommands.ApplyVoucher command = new VoucherCommands.ApplyVoucher(
                "user-1", "V-1", "order-1", new BigDecimal("50000"), "VND");

        assertThatThrownBy(() -> service.apply(command))
                .isInstanceOf(PromotionException.class)
                .hasFieldOrPropertyWithValue("errorCode",
                        PromotionErrorCode.USER_VOUCHER_RESERVED_BY_OTHER.getCode());
    }

    @Test
    void releaseClearsReservation() {
        mapperEchoes();
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(reservedVoucher(null)));
        when(voucherPersistencePort.findByCode("V-1")).thenReturn(Optional.of(platformVoucher(null)));
        when(userVoucherPersistencePort.findByUserAndCodeForUpdate("user-1", "V-1"))
                .thenReturn(Optional.of(reserved("order-1")));
        when(userVoucherPersistencePort.save(any(UserVoucher.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserVoucherResult result = service().release(new VoucherCommands.ReleaseVoucher(
                "user-1", "V-1", "order-1", "buyer cancelled"));

        assertThat(result.status()).isEqualTo(UserVoucherStatus.RELEASED.name());
        assertThat(result.reservedOrderId()).isNull();
    }

    @Test
    void releaseRejectsWhenOrderDoesNotMatch() {
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(reservedVoucher(null)));
        when(userVoucherPersistencePort.findByUserAndCodeForUpdate("user-1", "V-1"))
                .thenReturn(Optional.of(claimed()));

        VoucherService service = service();
        VoucherCommands.ReleaseVoucher command = new VoucherCommands.ReleaseVoucher(
                "user-1", "V-1", "order-1", "nope");

        assertThatThrownBy(() -> service.release(command))
                .isInstanceOf(PromotionException.class)
                .hasFieldOrPropertyWithValue("errorCode",
                        PromotionErrorCode.USER_VOUCHER_RESERVED_BY_OTHER.getCode());
    }

    @Test
    void releaseByOrderReturnsZeroWhenNoReservation() {
        when(userVoucherPersistencePort.findAllByReservedOrderIdForUpdate("order-1")).thenReturn(List.of());

        assertThat(service().releaseByOrder("order-1", "cancelled")).isZero();
        verify(userVoucherPersistencePort, never()).save(any());
    }

    @Test
    void releaseByOrderReleasesReservation() {
        when(userVoucherPersistencePort.findAllByReservedOrderIdForUpdate("order-1"))
                .thenReturn(List.of(reserved("order-1")));
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(reservedVoucher(null)));

        assertThat(service().releaseByOrder("order-1", "cancelled")).isEqualTo(1);
        verify(voucherPersistencePort).save(any(Voucher.class));
        verify(userVoucherPersistencePort).save(any(UserVoucher.class));
    }

    @Test
    void releaseByOrderToleratesMissingVoucher() {
        when(userVoucherPersistencePort.findAllByReservedOrderIdForUpdate("order-1"))
                .thenReturn(List.of(reserved("order-1")));
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.empty());

        assertThat(service().releaseByOrder("order-1", "cancelled")).isEqualTo(1);
        verify(voucherPersistencePort, never()).save(any());
    }

    @Test
    void releaseExpiredReservationsSkipsFailures() {
        UserVoucher releasable = reserved("order-1");
        UserVoucher failing = UserVoucher.claim("uv-2", "V-1", "user-1", CLOCK);
        when(userVoucherPersistencePort.findExpiredReservations(eq(NOW), anyInt()))
                .thenReturn(List.of(releasable, failing));
        when(userVoucherPersistencePort.findByIdForUpdate("uv-1")).thenReturn(Optional.of(releasable));
        when(userVoucherPersistencePort.findByIdForUpdate("uv-2")).thenReturn(Optional.of(failing));
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(reservedVoucher(null)));

        assertThat(service().releaseExpiredReservations(NOW, 10)).isEqualTo(1);
    }

    @Test
    void getMineThrowsWhenMissing() {
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "V-9")).thenReturn(Optional.empty());

        VoucherService service = service();

        assertThatThrownBy(() -> service.getMine("user-1", "V-9"))
                .isInstanceOf(PromotionException.class)
                .hasFieldOrPropertyWithValue("errorCode",
                        PromotionErrorCode.USER_VOUCHER_NOT_FOUND.getCode());
    }

    @Test
    void getMineReturnsBaseResultWhenVoucherRowMissing() {
        mapperEchoes();
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "V-1"))
                .thenReturn(Optional.of(claimed()));
        when(voucherPersistencePort.findByCode("V-1")).thenReturn(Optional.empty());

        UserVoucherResult result = service().getMine("user-1", "V-1");

        assertThat(result.voucherDiscountAmount()).isNull();
        assertThat(result.voucherScope()).isNull();
        assertThat(result.usable()).isFalse();
        assertThat(result.unusableReason()).isEqualTo("voucher-not-found");
    }

    @Test
    void getMineMarksVoucherUsableWhenCampaignIsRunning() {
        mapperEchoes();
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "V-1"))
                .thenReturn(Optional.of(claimed()));
        when(voucherPersistencePort.findByCode("V-1"))
                .thenReturn(Optional.of(platformVoucher("camp-1")));
        when(promotionCampaignPersistencePort.findById("camp-1"))
                .thenReturn(Optional.of(runningCampaign(null)));

        UserVoucherResult result = service().getMine("user-1", "V-1");

        assertThat(result.usable()).isTrue();
        assertThat(result.unusableReason()).isNull();
    }

    @Test
    void getMineMarksVoucherUnusableWhenCampaignHasEnded() {
        mapperEchoes();
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "V-1"))
                .thenReturn(Optional.of(claimed()));
        when(voucherPersistencePort.findByCode("V-1"))
                .thenReturn(Optional.of(platformVoucher("camp-ended")));
        PromotionCampaign ended = PromotionCampaign.create("camp-ended", "Ended",
                CampaignType.DISCOUNT, Money.of(new BigDecimal("1000000"), "VND"),
                NOW.minusSeconds(30), NOW.minusSeconds(10), "admin-1", CLOCK);
        ended.activate(CLOCK);
        ended.end(CLOCK);
        ended.pullEvents();
        when(promotionCampaignPersistencePort.findById("camp-ended"))
                .thenReturn(Optional.of(ended));

        UserVoucherResult result = service().getMine("user-1", "V-1");

        assertThat(result.usable()).isFalse();
        assertThat(result.unusableReason()).isEqualTo("campaign-not-running");
    }

    @Test
    void getMineMarksAlreadyAppliedVoucherUnusable() {
        mapperEchoes();
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "V-1"))
                .thenReturn(Optional.of(applied("order-1", Money.of(new BigDecimal("50000"), "VND"))));
        when(voucherPersistencePort.findByCode("V-1"))
                .thenReturn(Optional.of(platformVoucher("camp-1")));

        UserVoucherResult result = service().getMine("user-1", "V-1");

        assertThat(result.usable()).isFalse();
        assertThat(result.unusableReason()).isEqualTo("voucher-already-used");
    }

    @Test
    void listMineMapsEveryUserVoucher() {
        mapperEchoes();
        when(userVoucherPersistencePort.findByUser("user-1", 50))
                .thenReturn(List.of(claimed(), reserved("order-1")));
        when(voucherPersistencePort.findByCode("V-1")).thenReturn(Optional.of(platformVoucher(null)));

        assertThat(service().listMine("user-1", 50)).hasSize(2);
    }

    @Test
    void grantSuccessfullyClaimsNewUserVoucher() {
        mapperEchoes();
        Voucher voucher = platformVoucher(null);
        when(voucherPersistencePort.lockByCode("LATEDELIVERY15K")).thenReturn(Optional.of(voucher));
        when(voucherPersistencePort.findByCode("LATEDELIVERY15K")).thenReturn(Optional.of(voucher));
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "LATEDELIVERY15K")).thenReturn(Optional.empty());
        when(userVoucherPersistencePort.save(any(UserVoucher.class))).thenAnswer(inv -> inv.getArgument(0));

        UserVoucherResult result = service().grant(new VoucherCommands.GrantVoucher("user-1", "LATEDELIVERY15K", "compensation"));

        assertThat(result.voucherCode()).isEqualTo("LATEDELIVERY15K");
        assertThat(result.userId()).isEqualTo("user-1");
        verify(userVoucherPersistencePort).save(any(UserVoucher.class));
    }

    @Test
    void grantWhenAlreadyClaimedReturnsExistingIdempotently() {
        mapperEchoes();
        Voucher voucher = platformVoucher(null);
        UserVoucher existing = claimed();
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(voucher));
        when(voucherPersistencePort.findByCode("V-1")).thenReturn(Optional.of(voucher));
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "V-1")).thenReturn(Optional.of(existing));

        UserVoucherResult result = service().grant(new VoucherCommands.GrantVoucher("user-1", "V-1", "compensation"));

        assertThat(result.voucherCode()).isEqualTo("V-1");
        verify(userVoucherPersistencePort, never()).save(any(UserVoucher.class));
    }

    @Test
    void grantWithoutEntitlementReturnsExistingAppliedVoucherWithoutReclaiming() {
        // The legacy one-voucher-per-user-per-code path now returns the stored record
        // instead of clearing a spent voucher.
        mapperEchoes();
        Voucher voucher = platformVoucher(null);
        UserVoucher applied = applied("order-1", Money.of(new BigDecimal("15000"), "VND"));
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(voucher));
        when(voucherPersistencePort.findByCode("V-1")).thenReturn(Optional.of(voucher));
        when(userVoucherPersistencePort.findByUserAndCode("user-1", "V-1")).thenReturn(Optional.of(applied));

        UserVoucherResult result = service().grant(new VoucherCommands.GrantVoucher("user-1", "V-1", "new late delivery"));

        assertThat(result.status()).isEqualTo("APPLIED");
        verify(userVoucherPersistencePort, never()).save(any(UserVoucher.class));
    }

    @Test
    void grantWithEntitlementMintsSeparateVouchersPerDelivery() {
        // Two different late orders grant two independent vouchers for the same code.
        mapperEchoes();
        Voucher voucher = platformVoucher(null);
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(voucher));
        when(voucherPersistencePort.findByCode("V-1")).thenReturn(Optional.of(voucher));
        when(userVoucherPersistencePort.findByUserAndCodeAndEntitlement("user-1", "V-1", "order-1"))
                .thenReturn(Optional.empty());
        when(userVoucherPersistencePort.findByUserAndCodeAndEntitlement("user-1", "V-1", "order-2"))
                .thenReturn(Optional.empty());
        when(userVoucherPersistencePort.save(any(UserVoucher.class))).thenAnswer(inv -> inv.getArgument(0));

        service().grant(new VoucherCommands.GrantVoucher("user-1", "V-1", "late 1", "order-1"));
        service().grant(new VoucherCommands.GrantVoucher("user-1", "V-1", "late 2", "order-2"));

        verify(userVoucherPersistencePort, Mockito.times(2)).save(any(UserVoucher.class));
    }

    @Test
    void grantWithEntitlementIsIdempotentOnRepeatedDelivery() {
        // A repeated delivered webhook for the same order returns the stored grant.
        mapperEchoes();
        Voucher voucher = platformVoucher(null);
        UserVoucher existing = claimed();
        when(voucherPersistencePort.lockByCode("V-1")).thenReturn(Optional.of(voucher));
        when(voucherPersistencePort.findByCode("V-1")).thenReturn(Optional.of(voucher));
        when(userVoucherPersistencePort.findByUserAndCodeAndEntitlement("user-1", "V-1", "order-1"))
                .thenReturn(Optional.of(existing));

        UserVoucherResult result = service().grant(new VoucherCommands.GrantVoucher("user-1", "V-1", "late", "order-1"));

        assertThat(result.voucherCode()).isEqualTo("V-1");
        verify(userVoucherPersistencePort, never()).save(any(UserVoucher.class));
    }
}
