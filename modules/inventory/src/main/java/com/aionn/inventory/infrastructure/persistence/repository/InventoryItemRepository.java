package com.aionn.inventory.infrastructure.persistence.repository;

import com.aionn.inventory.infrastructure.persistence.entity.InventoryItemEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.time.Instant;

public interface InventoryItemRepository
        extends JpaRepository<InventoryItemEntity, InventoryItemEntity.InventoryItemId> {

    /**
     * Pessimistic lock used to serialize concurrent reserve/commit/release on
     * the same row. Defined as a separate query method so the default
     * {@link #findById} stays free of locking and works inside read-only
     * transactions.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM InventoryItemEntity i WHERE i.id.skuId = :skuId AND i.id.warehouseId = :warehouseId")
    Optional<InventoryItemEntity> findForUpdate(@Param("skuId") String skuId, @Param("warehouseId") String warehouseId);

    @Modifying
    @Query(value = """
            INSERT INTO inventory_items
                (sku_id, warehouse_id, physical_qty, available_qty, safety_stock_qty,
                 is_locked, version, created_at, updated_at)
            VALUES (:skuId, :warehouseId, 0, 0, 0, false, 0, :now, :now)
            ON CONFLICT (sku_id, warehouse_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("skuId") String skuId, @Param("warehouseId") String warehouseId,
            @Param("now") Instant now);

    List<InventoryItemEntity> findByIdSkuIdAndIdWarehouseIdIn(String skuId, List<String> warehouseIds);

    List<InventoryItemEntity> findByIdSkuId(String skuId);

    /**
     * SKUs from the given set that can currently be shipped from at least one warehouse.
     *
     * <p>A projection rather than a per-SKU entity lookup: listing surfaces ask about hundreds of SKUs
     * at once, and resolving them one query each turns a single availability filter into hundreds of
     * round trips. Which warehouse serves an order is decided later by the warehouse selector, so only
     * the SKU set is needed here.
     */
    @Query("SELECT DISTINCT i.id.skuId FROM InventoryItemEntity i, WarehouseEntity w "
            + "WHERE w.warehouseId = i.id.warehouseId "
            + "AND w.status = :warehouseStatus "
            + "AND i.id.skuId IN :skuIds")
    List<String> findSkuIdsWithInventory(@Param("skuIds") Collection<String> skuIds,
            @Param("warehouseStatus") String warehouseStatus);

    @Query("SELECT DISTINCT i.id.skuId FROM InventoryItemEntity i, WarehouseEntity w "
            + "WHERE w.warehouseId = i.id.warehouseId "
            + "AND w.status = :warehouseStatus "
            + "AND i.id.skuId IN :skuIds AND i.availableQty > 0 AND i.locked = false")
    List<String> findAvailableSkuIds(@Param("skuIds") Collection<String> skuIds,
            @Param("warehouseStatus") String warehouseStatus);

    @Query("""
            SELECT i FROM InventoryItemEntity i
            WHERE i.id.warehouseId = :warehouseId
              AND LOWER(i.id.skuId) LIKE :search
              AND (:stockStatus = ''
                   OR (:stockStatus = 'locked' AND i.locked = true)
                   OR (:stockStatus = 'low' AND i.locked = false AND i.availableQty <= i.safetyStockQty))
            ORDER BY i.id.skuId ASC
            """)
    Page<InventoryItemEntity> searchByWarehouse(
            @Param("warehouseId") String warehouseId,
            @Param("search") String search,
            @Param("stockStatus") String stockStatus,
            Pageable pageable);

    @Query("SELECT i FROM InventoryItemEntity i WHERE i.availableQty < i.safetyStockQty "
            + "ORDER BY i.availableQty ASC, i.id.warehouseId ASC, i.id.skuId ASC")
    Page<InventoryItemEntity> findAllLowStock(Pageable pageable);

    @Query("""
            SELECT i FROM InventoryItemEntity i, WarehouseEntity w
             WHERE w.warehouseId = i.id.warehouseId
               AND (:merchantId IS NULL OR w.merchantId = :merchantId)
               AND (:searchPattern IS NULL
                    OR LOWER(i.id.skuId) LIKE :searchPattern
                    OR LOWER(i.id.warehouseId) LIKE :searchPattern)
               AND (:stockStatus = ''
                    OR (:stockStatus = 'locked' AND i.locked = true)
                    OR (:stockStatus = 'low' AND i.locked = false AND i.availableQty <= i.safetyStockQty))
             ORDER BY i.id.skuId ASC, i.id.warehouseId ASC
            """)
    Page<InventoryItemEntity> searchAdmin(
            @Param("merchantId") String merchantId,
            @Param("searchPattern") String searchPattern,
            @Param("stockStatus") String stockStatus,
            Pageable pageable);

    @Query("""
        SELECT i.id.skuId AS skuId,
               i.id.warehouseId AS warehouseId,
               i.physicalQty AS physicalQty,
               i.availableQty AS availableQty,
               i.safetyStockQty AS safetyStockQty
          FROM InventoryItemEntity i
          JOIN WarehouseEntity w ON w.warehouseId = i.id.warehouseId
         WHERE w.merchantId = :merchantId
           AND i.availableQty < i.safetyStockQty
        """)
    List<LowStockProjection> findLowStockForMerchant(@Param("merchantId") String merchantId);

    @Query("""
        SELECT COUNT(i) AS totalSkus,
               COALESCE(SUM(i.physicalQty), 0) AS physicalQty,
               COALESCE(SUM(i.availableQty), 0) AS availableQty,
               COALESCE(SUM(CASE WHEN i.locked = false AND i.availableQty <= i.safetyStockQty
                                 THEN 1 ELSE 0 END), 0) AS lowStockSkus,
               COALESCE(SUM(CASE WHEN i.locked = true THEN 1 ELSE 0 END), 0) AS lockedSkus
          FROM InventoryItemEntity i
        """)
    WarehouseStatsProjection summarizeAll();

    @Query("""
        SELECT COUNT(i) AS totalSkus,
               COALESCE(SUM(i.physicalQty), 0) AS physicalQty,
               COALESCE(SUM(i.availableQty), 0) AS availableQty,
               COALESCE(SUM(CASE WHEN i.locked = false AND i.availableQty <= i.safetyStockQty
                                 THEN 1 ELSE 0 END), 0) AS lowStockSkus,
               COALESCE(SUM(CASE WHEN i.locked = true THEN 1 ELSE 0 END), 0) AS lockedSkus
          FROM InventoryItemEntity i
         WHERE i.id.warehouseId = :warehouseId
        """)
    WarehouseStatsProjection summarizeByWarehouse(@Param("warehouseId") String warehouseId);

    interface WarehouseStatsProjection {
        Long getTotalSkus();

        Long getPhysicalQty();

        Long getAvailableQty();

        Long getLowStockSkus();

        Long getLockedSkus();
    }

    interface LowStockProjection {
        String getSkuId();

        String getWarehouseId();

        Integer getPhysicalQty();

        Integer getAvailableQty();

        Integer getSafetyStockQty();
    }
}

