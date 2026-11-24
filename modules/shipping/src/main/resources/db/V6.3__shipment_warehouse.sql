ALTER TABLE shipments ADD COLUMN warehouse_id VARCHAR(50);
CREATE INDEX idx_shipments_warehouse ON shipments (warehouse_id);
