package com.aionn.inventory.infrastructure.persistence.repository;

import com.aionn.inventory.infrastructure.persistence.entity.WarehouseEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface WarehouseRepository extends JpaRepository<WarehouseEntity, String> {

    List<WarehouseEntity> findByMerchantIdOrderByPriorityLevelDesc(String merchantId);

    @Query("""
            SELECT w FROM WarehouseEntity w
            WHERE w.merchantId = :merchantId
              AND (:status = '' OR w.status = :status)
              AND (LOWER(w.warehouseId) LIKE :search
                   OR LOWER(COALESCE(w.address, '')) LIKE :search)
            ORDER BY w.priorityLevel DESC
            """)
    Page<WarehouseEntity> searchByMerchant(
            @Param("merchantId") String merchantId,
            @Param("status") String status,
            @Param("search") String search,
            Pageable pageable);

    long countByMerchantId(String merchantId);

    long countByMerchantIdAndStatus(String merchantId, String status);

    @Query("""
            SELECT w FROM WarehouseEntity w
            WHERE (:status = '' OR w.status = :status)
              AND (LOWER(w.warehouseId) LIKE :search
                   OR LOWER(w.merchantId) LIKE :search
                   OR LOWER(COALESCE(w.pickupName, '')) LIKE :search
                   OR LOWER(COALESCE(w.address, '')) LIKE :search)
            ORDER BY w.createdAt DESC
            """)
    Page<WarehouseEntity> searchAll(
            @Param("status") String status,
            @Param("search") String search,
            Pageable pageable);

    @Query("""
            SELECT w FROM WarehouseEntity w
            WHERE (:status = '' OR w.status = :status)
              AND (LOWER(w.warehouseId) LIKE :search
                   OR LOWER(w.merchantId) LIKE :search
                   OR LOWER(COALESCE(w.pickupName, '')) LIKE :search
                   OR LOWER(COALESCE(w.address, '')) LIKE :search
                   OR w.merchantId IN :merchantIds)
            ORDER BY w.createdAt DESC
            """)
    Page<WarehouseEntity> searchAllByMerchantIds(
            @Param("status") String status,
            @Param("search") String search,
            @Param("merchantIds") List<String> merchantIds,
            Pageable pageable);
}

