package com.aionn.promotion.application.service;

import com.aionn.promotion.application.dto.voucher.command.VoucherCommands;
import com.aionn.promotion.application.dto.voucher.result.UserVoucherResult;
import com.aionn.promotion.application.mapper.UserVoucherResultMapper;
import com.aionn.promotion.application.policy.VoucherReservationPolicy;
import com.aionn.promotion.application.policy.PromotionLimitPolicy;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.promotion.application.port.out.PromotionCampaignPersistencePort;
import com.aionn.promotion.application.port.out.UserVoucherPersistencePort;
import com.aionn.promotion.application.port.out.VoucherPersistencePort;
import com.aionn.promotion.domain.exception.PromotionErrorCode;
import com.aionn.promotion.domain.exception.PromotionException;
import com.aionn.promotion.domain.model.PromotionCampaign;
import com.aionn.promotion.domain.valueobject.CampaignStatus;
import com.aionn.promotion.domain.valueobject.UserVoucherStatus;
import java.util.Optional;
import com.aionn.promotion.domain.model.UserVoucher;
import com.aionn.promotion.domain.model.Voucher;
import com.aionn.sharedkernel.domain.vo.Money;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class VoucherService {

    private final VoucherPersistencePort voucherPersistencePort;
    private final UserVoucherPersistencePort userVoucherPersistencePort;
    private final PromotionCampaignPersistencePort promotionCampaignPersistencePort;
    private final UserVoucherResultMapper mapper;
    private final EventPublisher eventPublisher;
    private final VoucherReservationPolicy reservationPolicy;
    private final PromotionLimitPolicy limitPolicy;
    private final Clock clock;

    @Transactional(readOnly = true)
    public VoucherPersistencePort.VoucherSummary countAvailable() {
        return voucherPersistencePort.countAvailable(clock.instant());
    }

    public UserVoucherResult claim(VoucherCommands.ClaimVoucher command) {
        Voucher voucher = voucherPersistencePort.lockByCode(command.voucherCode())
                .orElseThrow(() -> new PromotionException(PromotionErrorCode.VOUCHER_NOT_FOUND));
        PromotionCampaign campaign = runningCampaignOrNull(voucher);
        userVoucherPersistencePort.lockUserClaim(command.userId());
        enforceClaimLimit(command.userId(), campaign);

        userVoucherPersistencePort.findByUserAndCode(command.userId(), command.voucherCode())
                .ifPresent(existing -> {
                    throw new PromotionException(PromotionErrorCode.USER_VOUCHER_ALREADY_CLAIMED);
                });

        voucher.claimSlot(clock);
        UserVoucher uv = UserVoucher.claim(IdGenerator.ulid(), command.voucherCode(), command.userId(), clock);
        voucherPersistencePort.save(voucher);
        UserVoucher saved = userVoucherPersistencePort.save(uv);
        eventPublisher.publish(uv.pullEvents());
        return toResult(saved);
    }

    public UserVoucherResult grant(VoucherCommands.GrantVoucher command) {
        Voucher voucher = voucherPersistencePort.lockByCode(command.voucherCode())
                .orElseThrow(() -> new PromotionException(PromotionErrorCode.VOUCHER_NOT_FOUND));
        runningCampaignOrNull(voucher);

        Optional<UserVoucher> existingOpt = command.entitlementKey() != null
                ? userVoucherPersistencePort.findByUserAndCodeAndEntitlement(
                        command.userId(), command.voucherCode(), command.entitlementKey())
                : userVoucherPersistencePort.findByUserAndCode(command.userId(), command.voucherCode());
        if (existingOpt.isPresent()) {
            UserVoucher existing = existingOpt.get();
            log.info("Grant for user {} voucher {} entitlement {} already exists; returning existing.",
                    command.userId(), command.voucherCode(), command.entitlementKey());
            return toResult(existing);
        }

        voucher.claimSlot(clock);
        UserVoucher uv = UserVoucher.claim(IdGenerator.ulid(), command.voucherCode(), command.userId(),
                command.entitlementKey(), clock);
        voucherPersistencePort.save(voucher);
        UserVoucher saved = userVoucherPersistencePort.save(uv);
        eventPublisher.publish(uv.pullEvents());
        return toResult(saved);
    }

    public UserVoucherResult reserve(VoucherCommands.ReserveVoucher command) {
        Voucher voucher = voucherPersistencePort.lockByCode(command.voucherCode())
                .orElseThrow(() -> new PromotionException(PromotionErrorCode.VOUCHER_NOT_FOUND));
        PromotionCampaign campaign = runningCampaignOrNull(voucher);

        if (campaign != null && !campaign.getCondition().matches(command.orderValue(), command.orderCategoryIds())) {
            throw new PromotionException(PromotionErrorCode.CONDITION_NOT_MET);
        }
        if (!voucher.meetsMinimum(command.orderValue())) {
            throw new PromotionException(PromotionErrorCode.CONDITION_NOT_MET);
        }

        UserVoucher uv = userVoucherPersistencePort.findByUserAndCodeForUpdate(command.userId(), command.voucherCode())
                .orElseThrow(() -> new PromotionException(PromotionErrorCode.USER_VOUCHER_NOT_FOUND));
        if (uv.getStatus() == UserVoucherStatus.RESERVED) {
            if (command.orderId().equals(uv.getReservedOrderId())) {
                return toResult(uv);
            }
            throw new PromotionException(PromotionErrorCode.USER_VOUCHER_RESERVED_BY_OTHER);
        }
        Instant expiresAt = command.expiresAt() != null ? command.expiresAt()
                : reservationPolicy.expiresFrom(clock.instant());
        voucher.reserveSlot(clock);
        uv.reserve(command.orderId(), expiresAt, clock);

        voucherPersistencePort.save(voucher);
        UserVoucher saved = userVoucherPersistencePort.save(uv);
        eventPublisher.publish(uv.pullEvents());
        return toResult(saved);
    }

    public UserVoucherResult apply(VoucherCommands.ApplyVoucher command) {
        Voucher voucher = voucherPersistencePort.lockByCode(command.voucherCode())
                .orElseThrow(() -> new PromotionException(PromotionErrorCode.VOUCHER_NOT_FOUND));
        UserVoucher uv = userVoucherPersistencePort.findByUserAndCodeForUpdate(command.userId(), command.voucherCode())
                .orElseThrow(() -> new PromotionException(PromotionErrorCode.USER_VOUCHER_NOT_FOUND));
        if (uv.getStatus() == UserVoucherStatus.APPLIED) {
            if (command.orderId().equals(uv.getReservedOrderId())) {
                return toResult(uv);
            }
            throw new PromotionException(PromotionErrorCode.USER_VOUCHER_RESERVED_BY_OTHER);
        }
        PromotionCampaign campaign = voucher.getCampaignId() == null ? null
                : promotionCampaignPersistencePort.findByIdForUpdate(voucher.getCampaignId())
                        .orElseThrow(() -> new PromotionException(PromotionErrorCode.CAMPAIGN_NOT_FOUND));
        if (campaign != null) {
            campaign.ensureRunning(clock);
        }
        if (uv.getReservedOrderId() == null || !uv.getReservedOrderId().equals(command.orderId())) {
            throw new PromotionException(PromotionErrorCode.USER_VOUCHER_RESERVED_BY_OTHER);
        }
        String expectedCurrency = voucher.getDiscountAmount().currency();
        if (command.currency() != null && !command.currency().equalsIgnoreCase(expectedCurrency)) {
            throw new PromotionException(PromotionErrorCode.INVALID_ARGUMENT,
                    "Voucher currency does not match the order currency");
        }
        Money applied = Money.of(command.appliedAmount(),
                command.currency() == null ? expectedCurrency : command.currency());
        if (!applied.isPositive() || applied.isGreaterThan(voucher.getDiscountAmount())) {
            throw new PromotionException(PromotionErrorCode.INVALID_ARGUMENT,
                    "Applied amount must be positive and within the voucher value");
        }
        voucher.commitSlot(clock);
        if (campaign != null) {
            campaign.consumeBudget(applied, clock);
        }
        uv.apply(applied, clock);

        voucherPersistencePort.save(voucher);
        if (campaign != null) {
            promotionCampaignPersistencePort.save(campaign);
        }
        UserVoucher saved = userVoucherPersistencePort.save(uv);
        eventPublisher.publish(uv.pullEvents());
        return toResult(saved);
    }

    public UserVoucherResult release(VoucherCommands.ReleaseVoucher command) {
        Voucher voucher = voucherPersistencePort.lockByCode(command.voucherCode())
                .orElseThrow(() -> new PromotionException(PromotionErrorCode.VOUCHER_NOT_FOUND));
        UserVoucher uv = userVoucherPersistencePort.findByUserAndCodeForUpdate(command.userId(), command.voucherCode())
                .orElseThrow(() -> new PromotionException(PromotionErrorCode.USER_VOUCHER_NOT_FOUND));
        if (uv.getReservedOrderId() == null || !uv.getReservedOrderId().equals(command.orderId())) {
            throw new PromotionException(PromotionErrorCode.USER_VOUCHER_RESERVED_BY_OTHER);
        }
        // A RESERVED voucher holds a reserved slot; an APPLIED voucher already
        // committed that slot into usedCount, so the matching release must
        // decrement usedCount, not reservedCount.
        if (uv.getStatus() == UserVoucherStatus.APPLIED) {
            voucher.releaseCommittedSlot(clock);
        } else {
            voucher.releaseSlot(clock);
        }
        uv.release(command.reason(), clock);

        voucherPersistencePort.save(voucher);
        UserVoucher saved = userVoucherPersistencePort.save(uv);
        eventPublisher.publish(uv.pullEvents());
        return toResult(saved);
    }

    /**
     * Release any voucher reserved for the given orderId (e.g. when the order
     * is cancelled). Returns the number of vouchers released — 0 means no
     * reservation was found.
     */
    public int releaseByOrder(String orderId, String reason) {
        List<UserVoucher> vouchers = userVoucherPersistencePort.findAllByReservedOrderIdForUpdate(orderId);
        int released = 0;
        for (UserVoucher uv : vouchers) {
            Voucher voucher = voucherPersistencePort.lockByCode(uv.getVoucherCode()).orElse(null);
            if (voucher != null) {
                if (uv.getStatus() == UserVoucherStatus.APPLIED) {
                    voucher.releaseCommittedSlot(clock);
                } else {
                    voucher.releaseSlot(clock);
                }
                voucherPersistencePort.save(voucher);
            }
            uv.release(reason, clock);
            userVoucherPersistencePort.save(uv);
            eventPublisher.publish(uv.pullEvents());
            released++;
        }
        return released;
    }

    public int releaseExpiredReservations(Instant now, int batchSize) {
        List<UserVoucher> expired = userVoucherPersistencePort.findExpiredReservations(now, batchSize);
        int released = 0;
        for (UserVoucher candidate : expired) {
            try {
                UserVoucher uv = userVoucherPersistencePort.findByIdForUpdate(candidate.getUserVoucherId())
                        .orElse(null);
                if (uv == null) {
                    continue;
                }
                Voucher voucher = voucherPersistencePort.lockByCode(uv.getVoucherCode())
                        .orElse(null);
                if (voucher != null) {
                    voucher.releaseSlot(clock);
                    voucherPersistencePort.save(voucher);
                }
                uv.release("expired", clock);
                userVoucherPersistencePort.save(uv);
                eventPublisher.publish(uv.pullEvents());
                released++;
            } catch (RuntimeException ex) {
                log.warn("Skip release for {}: {}", candidate.getUserVoucherId(), ex.getMessage());
            }
        }
        return released;
    }

    @Transactional(readOnly = true)
    public UserVoucherResult getMine(String userId, String voucherCode) {
        return toResult(userVoucherPersistencePort.findByUserAndCode(userId, voucherCode)
                .orElseThrow(() -> new PromotionException(PromotionErrorCode.USER_VOUCHER_NOT_FOUND)));
    }

    @Transactional(readOnly = true)
    public List<UserVoucherResult> listMine(String userId, int limit) {
        return userVoucherPersistencePort.findByUser(userId, limit).stream().map(this::toResult).toList();
    }

    @Transactional(readOnly = true)
    public com.aionn.promotion.application.dto.voucher.result.UserVoucherPageResult pageMine(
            String userId, List<String> statuses, int page, int limit) {
        List<UserVoucherResult> content = userVoucherPersistencePort
                .searchByUser(userId, statuses, page, limit)
                .stream()
                .map(this::toResult)
                .toList();
        long total = userVoucherPersistencePort.countSearchByUser(userId, statuses);
        return new com.aionn.promotion.application.dto.voucher.result.UserVoucherPageResult(content, total);
    }

    private UserVoucherResult toResult(UserVoucher userVoucher) {
        UserVoucherResult base = mapper.toResult(userVoucher);
        Instant now = clock.instant();
        Voucher voucher = voucherPersistencePort.findByCode(userVoucher.getVoucherCode()).orElse(null);
        if (voucher == null) {
            return copyWithUsability(base, base.voucherDiscountAmount(), base.voucherCurrency(),
                    base.voucherScope(), base.voucherType(), base.merchantId(), base.voucherValidUntil(),
                    base.minOrderValue(), base.voucherUsageLimit(), base.voucherUsedCount(),
                    false, "voucher-not-found");
        }

        PromotionCampaign campaign = voucher.getCampaignId() == null ? null
                : promotionCampaignPersistencePort.findById(voucher.getCampaignId()).orElse(null);

        BigDecimal minOrderValue = voucher.getMinOrderValue();
        if (campaign != null) {
            BigDecimal campaignMin = campaign.getCondition().minOrderValue();
            if (campaignMin != null
                    && (minOrderValue == null || campaignMin.compareTo(minOrderValue) > 0)) {
                minOrderValue = campaignMin;
            }
        }

        String unusableReason = unusableReason(userVoucher, voucher, campaign, now);
        return copyWithUsability(base, voucher.getDiscountAmount().amount(), voucher.getDiscountAmount().currency(),
                voucher.getScope().name(), voucher.getType().name(), voucher.getMerchantId(), voucher.getValidUntil(),
                minOrderValue, voucher.getUsageLimit(), voucher.getUsedCount(),
                unusableReason == null, unusableReason);
    }

    private UserVoucherResult copyWithUsability(UserVoucherResult base, BigDecimal voucherDiscountAmount,
            String voucherCurrency, String voucherScope, String voucherType, String merchantId,
            Instant voucherValidUntil, BigDecimal minOrderValue, int voucherUsageLimit, int voucherUsedCount,
            boolean usable, String unusableReason) {
        return new UserVoucherResult(
                base.userVoucherId(), base.voucherCode(), base.userId(), base.status(),
                base.reservedOrderId(), base.appliedAmount(), base.currency(), base.claimedAt(),
                base.reservedAt(), base.reservedExpiresAt(), base.appliedAt(), base.releasedAt(),
                base.updatedAt(), voucherDiscountAmount, voucherCurrency, voucherScope, voucherType,
                merchantId, voucherValidUntil, minOrderValue, voucherUsageLimit, voucherUsedCount,
                usable, unusableReason);
    }

    /**
     * Explains why a wallet voucher cannot be used right now. The checkout picker hides these so a
     * user never selects a voucher that will only fail at order placement.
     */
    private String unusableReason(UserVoucher userVoucher, Voucher voucher, PromotionCampaign campaign, Instant now) {
        if (userVoucher.getStatus() == UserVoucherStatus.APPLIED) {
            return "voucher-already-used";
        }
        if (userVoucher.getStatus() == UserVoucherStatus.RESERVED) {
            return "voucher-reserved";
        }
        if (userVoucher.getStatus() == UserVoucherStatus.EXPIRED) {
            return "voucher-expired";
        }
        if (!voucher.isValidNow(now)) {
            return "voucher-not-usable";
        }
        if (voucher.remainingUses() <= 0) {
            return "voucher-sold-out";
        }
        if (campaign != null) {
            if (!isCampaignWindowOpen(campaign, now)) {
                return "campaign-not-running";
            }
            if (campaign.getBudgetRemaining() != null && !campaign.getBudgetRemaining().isPositive()) {
                return "campaign-budget-exhausted";
            }
        }
        return null;
    }

    private boolean isCampaignWindowOpen(PromotionCampaign campaign, Instant now) {
        CampaignStatus status = campaign.getStatus();
        if (status != CampaignStatus.RUNNING && status != CampaignStatus.SCHEDULED) {
            return false;
        }
        return !now.isBefore(campaign.getStartDate()) && now.isBefore(campaign.getEndDate());
    }

    private PromotionCampaign runningCampaignOrNull(Voucher voucher) {
        if (voucher.getCampaignId() == null) {
            return null;
        }
        PromotionCampaign campaign = promotionCampaignPersistencePort.findById(voucher.getCampaignId())
                .orElseThrow(() -> new PromotionException(PromotionErrorCode.CAMPAIGN_NOT_FOUND));
        campaign.ensureRunning(clock);
        return campaign;
    }

    private void enforceClaimLimit(String userId, PromotionCampaign campaign) {
        Instant dayStart = clock.instant()
                .atZone(ZoneId.of("Asia/Ho_Chi_Minh"))
                .toLocalDate()
                .atStartOfDay(ZoneId.of("Asia/Ho_Chi_Minh"))
                .toInstant();
        if (userVoucherPersistencePort.countByUserClaimedSince(userId, dayStart)
                >= limitPolicy.voucherClaimsPerUserPerDay()) {
            throw new PromotionException(PromotionErrorCode.USER_VOUCHER_DAILY_LIMIT_REACHED);
        }
        if (userVoucherPersistencePort.countActiveByUser(userId, clock.instant())
                >= limitPolicy.activeVouchersPerUser()) {
            throw new PromotionException(PromotionErrorCode.USER_VOUCHER_WALLET_LIMIT_REACHED);
        }
        if (campaign == null || campaign.getCondition().maxClaimsPerUser() == null) {
            return;
        }
        long claimed = userVoucherPersistencePort.countByUserAndCampaign(userId, campaign.getCampaignId());
        if (claimed >= campaign.getCondition().maxClaimsPerUser()) {
            throw new PromotionException(PromotionErrorCode.USER_VOUCHER_LIMIT_REACHED);
        }
    }
}
