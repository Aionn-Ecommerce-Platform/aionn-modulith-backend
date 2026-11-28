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

    @Query(value = """
            SELECT w.* FROM warehouses w
            LEFT JOIN merchants m ON m.merchant_id = w.merchant_id
            WHERE (:status = '' OR w.status = :status)
              AND (w.warehouse_id ILIKE :search
                   OR w.merchant_id ILIKE :search
                   OR COALESCE(w.pickup_name, '') ILIKE :search
                   OR COALESCE(w.address, '') ILIKE :search
                   OR COALESCE(m.name, '') ILIKE :search)
            ORDER BY w.created_at DESC
            """, countQuery = """
            SELECT COUNT(*) FROM warehouses w
            LEFT JOIN merchants m ON m.merchant_id = w.merchant_id
            WHERE (:status = '' OR w.status = :status)
              AND (w.warehouse_id ILIKE :search
                   OR w.merchant_id ILIKE :search
                   OR COALESCE(w.pickup_name, '') ILIKE :search
                   OR COALESCE(w.address, '') ILIKE :search
                   OR COALESCE(m.name, '') ILIKE :search)
            """, nativeQuery = true)
    Page<WarehouseEntity> searchAll(
            @Param("status") String status,
            @Param("search") String search,
            Pageable pageable);
}

