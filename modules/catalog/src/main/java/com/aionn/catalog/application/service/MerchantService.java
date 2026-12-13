package com.aionn.catalog.application.service;

import com.aionn.catalog.application.dto.merchant.command.ActivateMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.CloseMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.RegisterMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.SuspendMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.UpdateMerchantProfileCommand;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.catalog.application.port.out.merchant.MerchantPersistencePort;
import com.aionn.catalog.application.port.out.observability.CatalogMetricsPort;
import com.aionn.contracts.port.identity.AddressLookupPort;
import com.aionn.contracts.port.identity.KycVerificationPort;
import com.aionn.contracts.port.identity.UserRoleCommandPort;
import com.aionn.contracts.port.ordering.OrderQueryPort;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.catalog.domain.model.Merchant;
import com.aionn.sharedkernel.util.IdGenerator;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import com.aionn.sharedkernel.domain.vo.PhoneNumber;
import com.aionn.catalog.application.dto.common.PageResult;
import com.aionn.catalog.application.dto.merchant.result.MerchantAnalyticsResult;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class MerchantService {

    private final MerchantPersistencePort merchantPersistencePort;
    private final EventPublisher eventPublisher;
    private final OrderQueryPort orderQueryPort;
    private final AddressLookupPort addressLookupPort;
    private final KycVerificationPort kycVerificationPort;
    private final UserRoleCommandPort userRoleCommandPort;
    private final CatalogMetricsPort metricsPort;
    private final Clock clock;

    public Merchant register(RegisterMerchantCommand command) {
        if (merchantPersistencePort.existsByOwnerId(command.ownerId())) {
            throw new CatalogException(CatalogErrorCode.MERCHANT_ALREADY_EXISTS);
        }
        if (!command.acceptSellerTerms()) {
            throw new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                    "Seller terms must be accepted");
        }
        if (!kycVerificationPort.isApproved(command.ownerId())) {
            throw new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                    "KYC verification must be approved before registering as a merchant");
        }
        String businessType = normalizeBusinessType(command.businessType());
        String taxCode = trimToNull(command.taxCode());
        if (!"INDIVIDUAL".equals(businessType) && taxCode == null) {
            throw new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                    "Tax code is required for household and company sellers");
        }
        try {
            PhoneNumber.of(command.contactPhone());
        } catch (IllegalArgumentException ex) {
            throw new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                    "Invalid contact phone: " + command.contactPhone());
        }
        AddressLookupPort.ResolvedProvince province = addressLookupPort
                .resolveProvince(command.provinceCode())
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                        "Unknown province code: " + command.provinceCode()));

        Instant now = clock.instant();
        Merchant merchant = Merchant.register(
                IdGenerator.ulid(),
                command.ownerId(),
                command.name().trim(),
                trimToNull(command.description()),
                province.code(),
                province.name(),
                businessType,
                taxCode,
                trimToNull(command.pickupAddress()),
                command.contactPhone().trim(),
                now,
                clock);
        Merchant saved = merchantPersistencePort.save(merchant);
        // A seller must be able to open the merchant console as soon as the
        // storefront exists; the storefront itself still stays PENDING until
        // an admin activates it.
        userRoleCommandPort.ensureRole(command.ownerId(), "MERCHANT");
        eventPublisher.publish(merchant.pullEvents());
        metricsPort.merchantLifecycle("registered");
        return saved;
    }

    private static final Set<String> BUSINESS_TYPES = Set.of("INDIVIDUAL", "HOUSEHOLD", "COMPANY");

    private static String normalizeBusinessType(String value) {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!BUSINESS_TYPES.contains(normalized)) {
            throw new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                    "Unsupported business type: " + value);
        }
        return normalized;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public Merchant updateProfile(UpdateMerchantProfileCommand command) {
        Merchant merchant = ownedBy(command.merchantId(), command.ownerId());
        String provinceCode = command.provinceCode();
        String provinceName = null;
        if (provinceCode != null && !provinceCode.isBlank()) {
            provinceName = addressLookupPort.resolveProvince(provinceCode)
                    .orElseThrow(() -> new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                            "Unknown province code: " + command.provinceCode()))
                    .name();
        } else {
            provinceCode = null;
        }
        merchant.updateProfile(command.name(), command.logoUrl(), command.description(),
                provinceCode, provinceName, clock);
        Merchant saved = merchantPersistencePort.save(merchant);
        eventPublisher.publish(merchant.pullEvents());
        return saved;
    }

    public Merchant suspend(SuspendMerchantCommand command) {
        Merchant merchant = required(command.merchantId());
        merchant.suspend(command.adminId(), command.reason(), clock);
        Merchant saved = merchantPersistencePort.save(merchant);
        eventPublisher.publish(merchant.pullEvents());
        metricsPort.merchantLifecycle("suspended");
        return saved;
    }

    public Merchant activate(ActivateMerchantCommand command) {
        Merchant merchant = required(command.merchantId());
        List<String> missing = merchant.missingOnboardingFields();
        if (!missing.isEmpty()) {
            throw new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                    "Seller onboarding incomplete: " + String.join(", ", missing));
        }
        merchant.activate(command.adminId(), command.reason(), clock);
        Merchant saved = merchantPersistencePort.save(merchant);
        eventPublisher.publish(merchant.pullEvents());
        metricsPort.merchantLifecycle("activated");
        return saved;
    }

    public Merchant close(CloseMerchantCommand command) {
        Merchant merchant = command.adminOverride()
                ? required(command.merchantId())
                : ownedBy(command.merchantId(), command.ownerId());
        if (orderQueryPort.hasOpenOrdersForMerchant(merchant.getMerchantId())) {
            throw new CatalogException(CatalogErrorCode.MERCHANT_HAS_OPEN_ORDERS);
        }
        merchant.close(command.reason(), clock);
        Merchant saved = merchantPersistencePort.save(merchant);
        eventPublisher.publish(merchant.pullEvents());
        if (command.adminOverride()) {
            log.info("Admin {} closed merchant {}: {}",
                    command.ownerId(), saved.getMerchantId(), command.reason());
        }
        metricsPort.merchantLifecycle("closed");
        return saved;
    }

    @Transactional(readOnly = true)
    public Merchant get(String merchantId) {
        return required(merchantId);
    }

    @Transactional(readOnly = true)
    public Merchant getByOwner(String ownerId) {
        return merchantPersistencePort.findByOwnerId(ownerId)
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.MERCHANT_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public PageResult<Merchant> list(OffsetPagination pagination) {
        List<Merchant> merchants = merchantPersistencePort.list(pagination);
        long total = merchantPersistencePort.count();
        return new PageResult<>(merchants, pagination.page(), pagination.size(), total);
    }

    public PageResult<Merchant> list(OffsetPagination pagination, String search, String provinceCode) {
        MerchantPersistencePort.MerchantPage page =
                merchantPersistencePort.search(pagination, search, provinceCode);
        return new PageResult<>(
                page.content(), pagination.page(), pagination.size(), page.totalElements());
    }

    @Transactional(readOnly = true)
    public MerchantAnalyticsResult adminAnalytics(LocalDate from, LocalDate to) {
        Instant start = from.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        List<MerchantAnalyticsResult.SignupPoint> trend = merchantPersistencePort
                .countSignupsByDay(start, end).stream()
                .map(point -> new MerchantAnalyticsResult.SignupPoint(point.date(), point.count()))
                .toList();
        return new MerchantAnalyticsResult(
                merchantPersistencePort.count(),
                merchantPersistencePort.countByStatus("ACTIVE"),
                merchantPersistencePort.countByStatus("SUSPENDED"),
                merchantPersistencePort.countByStatus("CLOSED"),
                trend);
    }

    private Merchant required(String merchantId) {
        return merchantPersistencePort.findById(merchantId)
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.MERCHANT_NOT_FOUND));
    }

    private Merchant ownedBy(String merchantId, String ownerId) {
        Merchant merchant = required(merchantId);
        if (!merchant.getOwnerId().equals(ownerId)) {
            throw new CatalogException(CatalogErrorCode.MERCHANT_FORBIDDEN);
        }
        return merchant;
    }
}
