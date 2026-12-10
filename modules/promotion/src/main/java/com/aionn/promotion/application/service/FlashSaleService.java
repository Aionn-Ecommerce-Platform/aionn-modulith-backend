package com.aionn.promotion.application.service;

import com.aionn.promotion.application.dto.flashsale.command.FlashSaleCommands;
import com.aionn.promotion.application.dto.flashsale.result.ActiveFlashSaleResult;
import com.aionn.promotion.application.policy.PromotionDefaultsPolicy;
import com.aionn.promotion.application.policy.PromotionLimitPolicy;
import com.aionn.promotion.application.port.out.FlashSaleRegistrationPersistencePort;
import com.aionn.promotion.application.port.out.PromotionCampaignPersistencePort;
import com.aionn.promotion.domain.exception.PromotionErrorCode;
import com.aionn.promotion.domain.exception.PromotionException;
import com.aionn.promotion.domain.model.FlashSaleRegistration;
import com.aionn.promotion.domain.model.PromotionCampaign;
import com.aionn.promotion.domain.valueobject.CampaignType;
import com.aionn.promotion.domain.valueobject.FlashSaleRegistrationStatus;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.domain.vo.Money;
import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.contracts.port.catalog.PricingQueryPort;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional
public class FlashSaleService {

        private final FlashSaleRegistrationPersistencePort flashSaleRegistrationPersistencePort;
        private final PromotionCampaignPersistencePort promotionCampaignPersistencePort;
        private final MerchantQueryPort merchantQueryPort;
        private final PricingQueryPort pricingQueryPort;
        private final Clock clock;
        private final EventPublisher eventPublisher;
        private final PromotionDefaultsPolicy defaultsPolicy;
        private final PromotionLimitPolicy limitPolicy;

        public FlashSaleRegistration register(FlashSaleCommands.RegisterFlashSale command) {
                String merchantId = merchantQueryPort.findMerchantIdByOwnerId(command.ownerId())
                                .orElseThrow(() -> new PromotionException(PromotionErrorCode.INVALID_ARGUMENT,
                                                "No merchant registered for the authenticated user"));

                PromotionCampaign campaign = promotionCampaignPersistencePort.findById(command.campaignId())
                                .orElseThrow(() -> new PromotionException(PromotionErrorCode.CAMPAIGN_NOT_FOUND));
                if (campaign.getType() != CampaignType.FLASH_SALE) {
                        throw new PromotionException(PromotionErrorCode.INVALID_ARGUMENT,
                                        "Campaign is not a flash-sale");
                }
                if (campaign.getEndDate().isBefore(clock.instant())) {
                        throw new PromotionException(PromotionErrorCode.INVALID_ARGUMENT,
                                        "Flash-sale campaign has already ended");
                }

                flashSaleRegistrationPersistencePort.findActiveBySkuAndCampaign(command.campaignId(), command.skuId())
                                .ifPresent(existing -> {
                                        throw new PromotionException(PromotionErrorCode.FLASH_SALE_DUPLICATE);
                                });

                PricingQueryPort.SkuPricing pricing = pricingQueryPort
                                .resolvePricing(List.of(command.skuId()))
                                .get(command.skuId());
                if (pricing == null || !pricing.merchantId().equals(merchantId)) {
                        throw new PromotionException(PromotionErrorCode.INVALID_ARGUMENT,
                                        "SKU not owned by merchant or not found");
                }

                Money salePrice = Money.of(command.salePrice(),
                                command.currency() == null ? pricing.currency() : command.currency());
                FlashSaleRegistration reg = FlashSaleRegistration.submit(
                                IdGenerator.ulid(),
                                command.campaignId(),
                                merchantId,
                                command.productId(),
                                command.skuId(),
                                salePrice,
                                command.saleStock(), clock);
                FlashSaleRegistration saved;
                try {
                        saved = flashSaleRegistrationPersistencePort.save(reg);
                } catch (DataIntegrityViolationException ex) {
                        throw new PromotionException(PromotionErrorCode.FLASH_SALE_DUPLICATE);
                }
                eventPublisher.publish(reg.pullEvents());
                return saved;
        }

        public FlashSaleRegistration approve(FlashSaleCommands.ApproveFlashSale command) {
                FlashSaleRegistration reg = required(command.registrationId());
                PricingQueryPort.SkuPricing pricing = pricingQueryPort
                                .resolvePricing(List.of(reg.getSkuId()))
                                .get(reg.getSkuId());
                Money variantPrice = pricing == null ? null
                                : Money.of(pricing.price(), pricing.currency());
                reg.approve(command.adminId(), variantPrice, clock);
                FlashSaleRegistration saved = flashSaleRegistrationPersistencePort.save(reg);
                eventPublisher.publish(reg.pullEvents());
                return saved;
        }

        public FlashSaleRegistration reject(FlashSaleCommands.RejectFlashSale command) {
                FlashSaleRegistration reg = required(command.registrationId());
                reg.reject(command.adminId(), command.reason(), clock);
                FlashSaleRegistration saved = flashSaleRegistrationPersistencePort.save(reg);
                eventPublisher.publish(reg.pullEvents());
                return saved;
        }

        public FlashSaleRegistration cancel(FlashSaleCommands.CancelFlashSale command) {
                String merchantId = merchantQueryPort.findMerchantIdByOwnerId(command.ownerId())
                                .orElseThrow(() -> new PromotionException(PromotionErrorCode.INVALID_ARGUMENT,
                                                "No merchant registered for the authenticated user"));
                FlashSaleRegistration reg = required(command.registrationId());
                reg.cancel(merchantId, clock);
                FlashSaleRegistration saved = flashSaleRegistrationPersistencePort.save(reg);
                eventPublisher.publish(reg.pullEvents());
                return saved;
        }

        @Transactional(readOnly = true)
        public List<FlashSaleRegistration> listByMerchant(String ownerId,
                        FlashSaleRegistrationStatus status,
                        String search,
                        int limit) {
                String merchantId = merchantQueryPort.findMerchantIdByOwnerId(ownerId)
                                .orElseThrow(() -> new PromotionException(PromotionErrorCode.INVALID_ARGUMENT,
                                                "No merchant registered for the authenticated user"));
                int safeLimit = Math.min(Math.max(limit, 1), limitPolicy.maxRegistrationLimit());
                return flashSaleRegistrationPersistencePort.findByMerchant(merchantId, status,
                                normalizeSearch(search), safeLimit);
        }

        @Transactional(readOnly = true)
        public List<FlashSaleRegistration> listByStatus(FlashSaleRegistrationStatus status,
                        String search,
                        int limit) {
                int safeLimit = Math.min(Math.max(limit, 1), limitPolicy.maxRegistrationLimit());
                return flashSaleRegistrationPersistencePort.findByStatus(status, normalizeSearch(search), safeLimit);
        }

        private static String normalizeSearch(String search) {
                return search == null || search.isBlank() ? null : search.trim();
        }

        @Transactional(readOnly = true)
        public FlashSaleRegistration get(String registrationId) {
                return required(registrationId);
        }

        @Transactional(readOnly = true)
        public FlashSaleRegistration getOwned(String registrationId, String ownerId) {
                String merchantId = merchantQueryPort.findMerchantIdByOwnerId(ownerId)
                                .orElseThrow(() -> new PromotionException(PromotionErrorCode.FLASH_SALE_FORBIDDEN));
                FlashSaleRegistration registration = required(registrationId);
                if (!registration.getMerchantId().equals(merchantId)) {
                        throw new PromotionException(PromotionErrorCode.FLASH_SALE_FORBIDDEN);
                }
                return registration;
        }

        @Transactional(readOnly = true)
        public List<ActiveFlashSaleResult> listActive(int limit, Integer page, Integer size) {
                int safeLimit = Math.clamp((long) limit, 1, limitPolicy.maxActiveFlashSaleLimit());
                int safePage = page == null ? 0 : Math.max(0, page);
                int safeSize = size == null ? 0 : Math.clamp((long) size, 1, 100);
                // Limit RUNNING campaigns in the database first; then load their
                // approved items in one query. Filtering registrations before the
                // limit returned fewer (or zero) campaigns and triggered an N+1
                // campaign lookup per group.
                return resultsFor(
                                promotionCampaignPersistencePort.findRunning(clock.instant(), safeLimit),
                                safePage,
                                safeSize);
        }

        @Transactional(readOnly = true)
        public List<ActiveFlashSaleResult> listSlots(int limit) {
                int safeLimit = Math.clamp((long) limit, 1, limitPolicy.maxActiveFlashSaleLimit());
                return resultsFor(
                                promotionCampaignPersistencePort.findStorefrontSlots(clock.instant(), safeLimit),
                                0,
                                0);
        }

        private List<ActiveFlashSaleResult> resultsFor(
                        List<PromotionCampaign> campaigns,
                        int page,
                        int size) {
                if (campaigns.isEmpty()) {
                        return List.of();
                }
                List<String> campaignIds = campaigns.stream()
                                .map(PromotionCampaign::getCampaignId)
                                .toList();
                Map<String, List<FlashSaleRegistration>> byCampaign = new LinkedHashMap<>();
                for (FlashSaleRegistration reg : flashSaleRegistrationPersistencePort.findApprovedByCampaignIds(campaignIds)) {
                        byCampaign.computeIfAbsent(reg.getCampaignId(), k -> new ArrayList<>()).add(reg);
                }
                List<ActiveFlashSaleResult> out = new ArrayList<>();
                for (PromotionCampaign campaign : campaigns) {
                        ActiveFlashSaleResult result = activeCampaign(
                                        campaign, byCampaign.get(campaign.getCampaignId()), page, size);
                        if (result != null) {
                                out.add(result);
                        }
                }
                return out;
        }

        private ActiveFlashSaleResult activeCampaign(
                        PromotionCampaign campaign,
                        List<FlashSaleRegistration> registrations,
                        int page,
                        int size) {
                if (registrations == null || registrations.isEmpty()) {
                        return null;
                }
                List<FlashSaleRegistration> pageRegistrations = pageOf(registrations, page, size);
                if (size > 0 && pageRegistrations.isEmpty()) {
                        return null;
                }
                List<ActiveFlashSaleResult.Item> items = pageRegistrations.stream()
                                .map(registration -> toItem(registration, defaultsPolicy.defaultCurrency()))
                                .toList();
                List<BigDecimal> prices = registrations.stream()
                                .filter(registration -> registration.getSalePrice() != null)
                                .filter(registration -> registration.getSalePrice().currency()
                                                .equalsIgnoreCase(campaign.getBudget().currency()))
                                .map(FlashSaleService::salePrice)
                                .toList();
                BigDecimal minSalePrice = prices.stream().min(BigDecimal::compareTo).orElse(null);
                BigDecimal maxSalePrice = prices.stream().max(BigDecimal::compareTo).orElse(null);
                long totalSold = registrations.stream()
                                .mapToLong(FlashSaleRegistration::getSoldCount)
                                .sum();
                long totalStock = registrations.stream()
                                .mapToLong(FlashSaleRegistration::getSaleStock)
                                .sum();
                return new ActiveFlashSaleResult(
                                campaign.getCampaignId(), campaign.getName(),
                                campaign.getStartDate(), campaign.getEndDate(), items,
                                page,
                                size > 0 ? size : registrations.size(),
                                registrations.size(),
                                totalSold,
                                totalStock,
                                minSalePrice,
                                maxSalePrice);
        }

        private ActiveFlashSaleResult.Item toItem(
                        FlashSaleRegistration registration, String defaultCurrency) {
                return new ActiveFlashSaleResult.Item(
                                registration.getRegistrationId(), registration.getProductId(),
                                registration.getSkuId(), registration.getMerchantId(),
                                registration.getSalePrice() == null ? BigDecimal.ZERO
                                                : registration.getSalePrice().amount(),
                                registration.getSalePrice() == null ? defaultCurrency
                                                : registration.getSalePrice().currency(),
                                registration.getSaleStock(), registration.getSoldCount());
        }

        private static List<FlashSaleRegistration> pageOf(
                        List<FlashSaleRegistration> registrations, int page, int size) {
                if (size <= 0) {
                        return registrations;
                }
                int from = (int) Math.min((long) page * size, registrations.size());
                int to = Math.min(from + size, registrations.size());
                return registrations.subList(from, to);
        }

        private static BigDecimal salePrice(FlashSaleRegistration registration) {
                return registration.getSalePrice().amount();
        }

        private FlashSaleRegistration required(String registrationId) {
                return flashSaleRegistrationPersistencePort.findById(registrationId)
                                .orElseThrow(() -> new PromotionException(PromotionErrorCode.FLASH_SALE_NOT_FOUND));
        }
}
