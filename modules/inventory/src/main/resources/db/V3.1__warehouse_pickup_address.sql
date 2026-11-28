ALTER TABLE warehouses
    ADD COLUMN pickup_name VARCHAR(255),
    ADD COLUMN pickup_phone VARCHAR(32),
    ADD COLUMN province_code VARCHAR(20),
    ADD COLUMN district_code VARCHAR(20),
    ADD COLUMN ward_code VARCHAR(20);
