package com.aionn.promotion.infrastructure.persistence.repository;

import com.aionn.promotion.infrastructure.persistence.entity.FlashSaleRegistrationEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FlashSaleRegistrationRepository extends JpaRepository<FlashSaleRegistrationEntity, String> {

    @Query("""
            SELECT r FROM FlashSaleRegistrationEntity r
              WHERE r.campaignId = :campaignId AND r.skuId = :skuId
                AND r.status IN ('PENDING','APPROVED')
            """)
    Optional<FlashSaleRegistrationEntity> findActiveBySkuAndCampaign(String campaignId, String skuId);

    @Query("""
            SELECT r FROM FlashSaleRegistrationEntity r
              WHERE r.merchantId = :merchantId
                AND (:status IS NULL OR r.status = :status)
                AND (:search IS NULL OR LOWER(r.productId) LIKE LOWER(CONCAT('%', :search, '%'))
                     OR LOWER(r.skuId) LIKE LOWER(CONCAT('%', :search, '%'))
                     OR LOWER(r.campaignId) LIKE LOWER(CONCAT('%', :search, '%')))
              ORDER BY r.submittedAt DESC
            """)
    List<FlashSaleRegistrationEntity> findByMerchant(String merchantId, String status, String search,
            Pageable pageable);

    @Query("""
            SELECT r FROM FlashSaleRegistrationEntity r
              WHERE r.campaignId = :campaignId
                AND (:status IS NULL OR r.status = :status)
              ORDER BY r.submittedAt DESC
            """)
    List<FlashSaleRegistrationEntity> findByCampaign(String campaignId, String status, Pageable pageable);

    @Query(value = """
            SELECT r.* FROM flash_sale_registrations r
            LEFT JOIN products p ON p.product_id = r.product_id
            LEFT JOIN merchants m ON m.merchant_id = r.merchant_id
            LEFT JOIN promotion_campaigns c ON c.campaign_id = r.campaign_id
            WHERE r.status = :status
              AND (:search IS NULL
                   OR r.registration_id ILIKE CONCAT('%', :search, '%')
                   OR r.campaign_id ILIKE CONCAT('%', :search, '%')
                   OR r.merchant_id ILIKE CONCAT('%', :search, '%')
                   OR r.product_id ILIKE CONCAT('%', :search, '%')
                   OR r.sku_id ILIKE CONCAT('%', :search, '%')
                   OR p.name ILIKE CONCAT('%', :search, '%')
                   OR m.name ILIKE CONCAT('%', :search, '%')
                   OR c.name ILIKE CONCAT('%', :search, '%'))
            ORDER BY r.submitted_at DESC
            """, nativeQuery = true)
    List<FlashSaleRegistrationEntity> findByStatusAndSearch(@Param("status") String status,
            @Param("search") String search,
            Pageable pageable);

    @Query("""
            SELECT r FROM FlashSaleRegistrationEntity r
              JOIN PromotionCampaignEntity c ON c.campaignId = r.campaignId
              WHERE r.status = 'APPROVED'
                AND c.status = 'RUNNING'
                AND r.skuId IN :skuIds
            """)
    List<FlashSaleRegistrationEntity> findApprovedRunningBySkuIds(List<String> skuIds);

    @Query("""
            SELECT r FROM FlashSaleRegistrationEntity r
              JOIN PromotionCampaignEntity c ON c.campaignId = r.campaignId
              WHERE r.status = 'APPROVED'
                AND c.status = 'RUNNING'
                AND r.productId IN :productIds
            """)
    List<FlashSaleRegistrationEntity> findApprovedRunningByProductIds(List<String> productIds);

    @Query("""
            SELECT r FROM FlashSaleRegistrationEntity r
              WHERE r.status = 'APPROVED'
                AND r.campaignId IN :campaignIds
              ORDER BY r.submittedAt ASC, r.registrationId ASC
            """)
    List<FlashSaleRegistrationEntity> findApprovedByCampaignIds(List<String> campaignIds);
}
