-- Align every seeded inventory item with a warehouse owned by the SKU's product merchant.
-- The generated demo fixtures originally distributed stock randomly across warehouses,
-- which made checkout fail with "No warehouse has available stock" for mismatched SKUs.
WITH merchant_warehouse AS (
    SELECT DISTINCT ON (merchant_id)
           merchant_id,
           warehouse_id
      FROM warehouses
     WHERE status = 'ACTIVE'
     ORDER BY merchant_id, priority_level, warehouse_id
),
sku_merchant AS (
    SELECT pv.sku_id,
           p.merchant_id
      FROM product_variants pv
      JOIN products p ON p.product_id = pv.product_id
)
UPDATE inventory_items ii
   SET warehouse_id = mw.warehouse_id,
       version = ii.version + 1,
       updated_at = NOW()
  FROM sku_merchant sm
  JOIN merchant_warehouse mw ON mw.merchant_id = sm.merchant_id
 WHERE ii.sku_id = sm.sku_id
   AND ii.warehouse_id <> mw.warehouse_id
   AND NOT EXISTS (
       SELECT 1
         FROM inventory_items existing
        WHERE existing.sku_id = ii.sku_id
          AND existing.warehouse_id = mw.warehouse_id
   );
