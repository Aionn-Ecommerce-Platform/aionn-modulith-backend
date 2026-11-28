-- Free-shipping thresholds are no longer supported: shipping is always charged.
ALTER TABLE shipping_rates DROP COLUMN IF EXISTS free_shipping_threshold;
