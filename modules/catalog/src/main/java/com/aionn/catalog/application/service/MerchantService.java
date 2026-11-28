package com.aionn.catalog.application.service;

import java.math.BigDecimal;

import com.aionn.catalog.application.dto.merchant.command.ActivateMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.CloseMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.RegisterMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.SuspendMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.UpdateMerchantProfileCommand;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.catalog.application.port.out.merchant.MerchantPersistencePort;
import com.aionn.catalog.application.port.out.observability.CatalogMetricsPort;
import com.aionn.contracts.port.identity.AddressLookupPort;
import com.aionn.contracts.port.ordering.OrderQueryPort;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.catalog.domain.model.Merchant;
import com.aionn.sharedkernel.util.IdGenerator;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import com.aionn.catalog.application.port.out.settings.CatalogSettingsPort;
import com.aionn.catalog.application.dto.common.PageResult;
import com.aionn.catalog.application.dto.merchant.command.UpdateMerchantCommissionRateCommand;
import com.aionn.catalog.application.dto.merchant.result.MerchantAnalyticsResult;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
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
    private final CatalogMetricsPort metricsPort;
    private final CatalogSettingsPort catalogSettingsPort;
    private final Clock clock;

    public Merchant register(RegisterMerchantCommand command) {
        if (merchantPersistencePort.existsByOwnerId(command.ownerId())) {
            throw new CatalogException(CatalogErrorCode.MERCHANT_ALREADY_EXISTS);
        }
        BigDecimal rate = catalogSettingsPort.getDefaultCommissionRate();
        Merchant merchant = Merchant.register(IdGenerator.ulid(), command.ownerId(), command.name(), rate, clock);
        Merchant saved = merchantPersistencePort.save(merchant);
        eventPublisher.publish(merchant.pullEvents());
        metricsPort.merchantLifecycle("registered");
        return saved;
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
        merchant.activate(command.adminId(), command.reason(), clock);
        Merchant saved = merchantPersistencePort.save(merchant);
        eventPublisher.publish(merchant.pullEvents());
        metricsPort.merchantLifecycle("activated");
        return saved;
    }

    public Merchant close(CloseMerchantCommand command) {
        Merchant merchant = ownedBy(command.merchantId(), command.ownerId());
        if (orderQueryPort.hasOpenOrdersForMerchant(merchant.getMerchantId())) {
            throw new CatalogException(CatalogErrorCode.MERCHANT_HAS_OPEN_ORDERS);
        }
        merchant.close(command.reason(), clock);
        Merchant saved = merchantPersistencePort.save(merchant);
        eventPublisher.publish(merchant.pullEvents());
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

    public Merchant updateCommissionRate(UpdateMerchantCommissionRateCommand command) {
        Merchant merchant = required(command.merchantId());
        merchant.updateCommissionRate(command.commissionRate(), clock);
        Merchant saved = merchantPersistencePort.save(merchant);
        eventPublisher.publish(merchant.pullEvents());
        return saved;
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
