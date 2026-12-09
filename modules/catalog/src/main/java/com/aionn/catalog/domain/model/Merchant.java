package com.aionn.catalog.domain.model;

import com.aionn.sharedkernel.domain.Guard;
import com.aionn.sharedkernel.domain.model.AggregateRoot;
import com.aionn.catalog.domain.event.MerchantEvents;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.catalog.domain.valueobject.MerchantStatus;
import lombok.Getter;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Getter
public class Merchant extends AggregateRoot {

    private final String merchantId;
    private final String ownerId;
    private String name;
    private String logoUrl;
    private String description;
    private String provinceCode;
    private String provinceName;
    private String businessType;
    private String taxCode;
    private String pickupAddress;
    private String contactPhone;
    private Instant sellerTermsAcceptedAt;
    private MerchantStatus status;
    private String stripeAccountId;
    private boolean stripeChargesEnabled;
    private boolean stripePayoutsEnabled;
    private final Instant createdAt;
    private Instant updatedAt;

    public Merchant(
            String merchantId,
            String ownerId,
            String name,
            String logoUrl,
            String description,
            String provinceCode,
            String provinceName,
            String businessType,
            String taxCode,
            String pickupAddress,
            String contactPhone,
            Instant sellerTermsAcceptedAt,
            MerchantStatus status,
            String stripeAccountId,
            boolean stripeChargesEnabled,
            boolean stripePayoutsEnabled,
            Instant createdAt,
            Instant updatedAt) {
        this.merchantId = merchantId;
        this.ownerId = ownerId;
        this.name = name;
        this.logoUrl = logoUrl;
        this.description = description;
        this.provinceCode = provinceCode;
        this.provinceName = provinceName;
        this.businessType = businessType;
        this.taxCode = taxCode;
        this.pickupAddress = pickupAddress;
        this.contactPhone = contactPhone;
        this.sellerTermsAcceptedAt = sellerTermsAcceptedAt;
        this.status = status;
        this.stripeAccountId = stripeAccountId;
        this.stripeChargesEnabled = stripeChargesEnabled;
        this.stripePayoutsEnabled = stripePayoutsEnabled;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Merchant register(
            String merchantId,
            String ownerId,
            String name,
            Clock clock) {
        return register(merchantId, ownerId, name, null, null, null,
                "INDIVIDUAL", null, null, null, clock.instant(), clock);
    }

    public static Merchant register(
            String merchantId,
            String ownerId,
            String name,
            String description,
            String provinceCode,
            String provinceName,
            String businessType,
            String taxCode,
            String pickupAddress,
            String contactPhone,
            Instant sellerTermsAcceptedAt,
            Clock clock) {
        Instant now = clock.instant();
        Merchant merchant = new Merchant(
                merchantId, ownerId, name, null, description, provinceCode, provinceName,
                businessType, taxCode, pickupAddress, contactPhone, sellerTermsAcceptedAt,
                MerchantStatus.PENDING, null, false, false, now, now);
        merchant.registerEvent(new MerchantEvents.MerchantRegistered(
                merchantId, ownerId, name, MerchantStatus.PENDING.name(), now));
        return merchant;
    }

    public void linkStripeAccount(String stripeAccountId, Clock clock) {
        this.stripeAccountId = stripeAccountId;
        this.updatedAt = clock.instant();
    }

    public void updateStripeCapabilities(boolean chargesEnabled, boolean payoutsEnabled, Clock clock) {
        this.stripeChargesEnabled = chargesEnabled;
        this.stripePayoutsEnabled = payoutsEnabled;
        this.updatedAt = clock.instant();
    }

    public void updateProfile(String name, String logoUrl, String description,
            String provinceCode, String provinceName, Clock clock) {
        if (name == null || name.isBlank()) {
            throw new CatalogException(CatalogErrorCode.INVALID_ARGUMENT, "name must not be blank");
        }
        this.name = name.trim();
        this.logoUrl = logoUrl;
        this.description = description;
        boolean provinceChanged = !Objects.equals(this.provinceCode, provinceCode);
        this.provinceCode = provinceCode;
        this.provinceName = provinceName;
        this.updatedAt = clock.instant();
        if (this.status == MerchantStatus.PENDING) {
            this.status = MerchantStatus.ACTIVE;
        }
        registerEvent(new MerchantEvents.MerchantProfileUpdated(merchantId, this.name, logoUrl, description,
                provinceCode, provinceName, provinceChanged, updatedAt));
    }

    public void suspend(String adminId, String reason, Clock clock) {
        ensureTransitionAllowed(MerchantStatus.SUSPENDED);
        this.status = MerchantStatus.SUSPENDED;
        this.updatedAt = clock.instant();
        registerEvent(new MerchantEvents.MerchantSuspended(merchantId, reason, adminId, updatedAt, updatedAt));
    }

    public void activate(String adminId, String reason, Clock clock) {
        ensureTransitionAllowed(MerchantStatus.ACTIVE);
        this.status = MerchantStatus.ACTIVE;
        this.updatedAt = clock.instant();
        registerEvent(new MerchantEvents.MerchantActivated(merchantId, adminId, reason, updatedAt, updatedAt));
    }

    public void close(String reason, Clock clock) {
        ensureTransitionAllowed(MerchantStatus.CLOSED);
        this.status = MerchantStatus.CLOSED;
        this.updatedAt = clock.instant();
        registerEvent(new MerchantEvents.MerchantClosed(merchantId, reason, updatedAt, updatedAt));
    }

    /**
     * Fields a seller must complete before the storefront may go live.
     *
     * <p>Registration already collects these, but legacy or seeded records can
     * miss them. Keeping the rule on the aggregate lets activation and any
     * future publish gate share one definition.
     */
    public List<String> missingOnboardingFields() {
        List<String> missing = new ArrayList<>();
        if (isBlank(pickupAddress)) {
            missing.add("pickupAddress");
        }
        if (isBlank(contactPhone)) {
            missing.add("contactPhone");
        }
        if (sellerTermsAcceptedAt == null) {
            missing.add("sellerTerms");
        }
        if (!"INDIVIDUAL".equals(businessType) && isBlank(taxCode)) {
            missing.add("taxCode");
        }
        return List.copyOf(missing);
    }

    public boolean isOnboardingComplete() {
        return missingOnboardingFields().isEmpty();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private void ensureTransitionAllowed(MerchantStatus next) {
        Guard.require(status.canTransitionTo(next),
                () -> new CatalogException(CatalogErrorCode.MERCHANT_INVALID_TRANSITION,
                        "Cannot transition merchant from " + status + " to " + next));
    }

    @Override
    protected String aggregateId() {
        return merchantId;
    }
}
