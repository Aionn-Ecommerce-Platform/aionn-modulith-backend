ALTER TABLE shipments ADD COLUMN shipment_type VARCHAR(20) NOT NULL DEFAULT 'OUTBOUND';
ALTER TABLE shipments ADD COLUMN return_id VARCHAR(50);
ALTER TABLE shipments ADD COLUMN from_full_name VARCHAR(255);
ALTER TABLE shipments ADD COLUMN from_phone VARCHAR(30);
ALTER TABLE shipments ADD COLUMN from_address_line TEXT;
ALTER TABLE shipments ADD COLUMN from_ward_code VARCHAR(30);
ALTER TABLE shipments ADD COLUMN from_district_id VARCHAR(30);
ALTER TABLE shipments ADD COLUMN from_province_code VARCHAR(30);

ALTER TABLE shipments ADD CONSTRAINT chk_shipments_type CHECK (shipment_type IN ('OUTBOUND', 'RETURN'));
CREATE INDEX idx_shipments_return ON shipments (return_id);
