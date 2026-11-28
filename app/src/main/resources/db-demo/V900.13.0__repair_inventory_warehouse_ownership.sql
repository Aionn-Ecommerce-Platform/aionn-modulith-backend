-- Some seeded SKUs carried stock rows under another merchant's warehouse, so
-- checkout could not resolve a warehouse for the product's own merchant and
-- reservation failed with a null warehouse id. Move each such stock row to the
-- product merchant's highest-priority active warehouse.
WITH mapping AS (
    SELECT i.sku_id,
           i.warehouse_id AS old_warehouse_id,
           target.warehouse_id AS new_warehouse_id
    FROM inventory_items i
    JOIN product_variants pv ON pv.sku_id = i.sku_id
    JOIN products p ON p.product_id = pv.product_id
    JOIN warehouses current_w ON current_w.warehouse_id = i.warehouse_id
    JOIN LATERAL (
        SELECT w.warehouse_id
        FROM warehouses w
        WHERE w.merchant_id = p.merchant_id
          AND w.status = 'ACTIVE'
        ORDER BY w.priority_level DESC, w.warehouse_id
        LIMIT 1
    ) target ON TRUE
    WHERE current_w.merchant_id IS DISTINCT FROM p.merchant_id
      AND NOT EXISTS (
          SELECT 1
          FROM inventory_items existing
          WHERE existing.sku_id = i.sku_id
            AND existing.warehouse_id = target.warehouse_id
      )
)
UPDATE inventory_items i
SET warehouse_id = mapping.new_warehouse_id,
    updated_at = NOW()
FROM mapping
WHERE i.sku_id = mapping.sku_id
  AND i.warehouse_id = mapping.old_warehouse_id;
