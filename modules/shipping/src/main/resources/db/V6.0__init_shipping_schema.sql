CREATE TABLE shipments (
    shipment_id            VARCHAR(50) PRIMARY KEY,
    order_id               VARCHAR(50) NOT NULL,
    merchant_id            VARCHAR(50) NOT NULL,
    user_id                VARCHAR(50) NOT NULL,
    tracking_code          VARCHAR(100),
    carrier_order_id       VARCHAR(100),
    label_url              TEXT,
    weight_gram            INT NOT NULL DEFAULT 0,
    length_cm              NUMERIC(8,2),
    width_cm               NUMERIC(8,2),
    height_cm              NUMERIC(8,2),
    to_full_name           VARCHAR(255),
    to_phone               VARCHAR(30),
    to_address_line        TEXT,
    to_ward_code           VARCHAR(30),
    to_district_id         VARCHAR(30),
    to_province_code       VARCHAR(30),
    to_country_code        VARCHAR(5),
    cod_amount             NUMERIC(18,2),
    shipping_fee           NUMERIC(18,2),
    currency               VARCHAR(3),
    current_location       VARCHAR(255),
    shipper_name           VARCHAR(255),
    shipper_phone          VARCHAR(30),
    signature_url          TEXT,
    attempt_count          INT NOT NULL DEFAULT 0,
    last_failure_reason    TEXT,
    issue_type             VARCHAR(50),
    issue_resolution       TEXT,
    expected_delivery_date TIMESTAMPTZ,
    status                 VARCHAR(30) NOT NULL DEFAULT 'REQUESTED',
    version                BIGINT      NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    picked_at              TIMESTAMPTZ,
    delivered_at           TIMESTAMPTZ,
    cancelled_at           TIMESTAMPTZ,
    returned_at            TIMESTAMPTZ,
    last_polled_at         TIMESTAMPTZ
);
CREATE INDEX idx_shipments_order           ON shipments(order_id);
CREATE INDEX idx_shipments_merchant        ON shipments(merchant_id);
CREATE INDEX idx_shipments_user            ON shipments(user_id);
CREATE UNIQUE INDEX idx_shipments_tracking ON shipments(tracking_code) WHERE tracking_code IS NOT NULL;
CREATE INDEX idx_shipments_status          ON shipments(status);
CREATE INDEX idx_shipments_active_tracking ON shipments(status, tracking_code)
    WHERE status NOT IN ('DELIVERED','CANCELLED','RETURNED') AND tracking_code IS NOT NULL;
CREATE INDEX idx_shipments_last_polled     ON shipments(status, last_polled_at);

CREATE TABLE shipping_rates (
    rate_id                  VARCHAR(50) PRIMARY KEY,
    zone_code                VARCHAR(50) NOT NULL UNIQUE,
    base_fee                 NUMERIC(18,2) NOT NULL,
    currency                 VARCHAR(3)    NOT NULL,
    condition                TEXT,
    base_weight_gram         INTEGER       NOT NULL DEFAULT 1000,
    step_weight_gram         INTEGER       NOT NULL DEFAULT 500,
    step_fee                 NUMERIC(18,2) NOT NULL DEFAULT 0,
    max_fee                  NUMERIC(18,2),
    free_shipping_threshold  NUMERIC(18,2),
    express_extra_fee        NUMERIC(18,2) NOT NULL DEFAULT 0,
    express_eta_days         INT,
    version                  BIGINT        NOT NULL DEFAULT 0,
    created_at               TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_rate_base_weight_pos CHECK (base_weight_gram > 0),
    CONSTRAINT chk_rate_step_weight_pos CHECK (step_weight_gram > 0),
    CONSTRAINT chk_rate_step_fee_nonneg CHECK (step_fee >= 0),
    CONSTRAINT chk_rate_max_fee_nonneg CHECK (max_fee IS NULL OR max_fee >= 0)
);

-- Baseline domestic fallback rates.
INSERT INTO shipping_rates (
    rate_id, zone_code, base_fee, currency, condition, step_fee,
    free_shipping_threshold, express_extra_fee, express_eta_days,
    version, created_at, updated_at
) VALUES
('SR_VN_HN', '01', 30000.0, 'VND', 'Hanoi Delivery', 5000, 500000, 20000, 1, 0, NOW(), NOW()),
('SR_VN_SG', '79', 35000.0, 'VND', 'HCMC Delivery', 5000, 500000, 20000, 1, 0, NOW(), NOW()),
('SR_VN_DN', '48', 40000.0, 'VND', 'Da Nang Delivery', 5000, 500000, 20000, 1, 0, NOW(), NOW());

CREATE TABLE processed_carrier_webhooks (
    event_id     VARCHAR(150) PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- V6.1__add_shipment_tracking_and_events.sql
ALTER TABLE shipments
    ADD COLUMN registered_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN in_transit_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN out_for_delivery_at TIMESTAMP WITH TIME ZONE;

CREATE TABLE shipment_events (
    event_id VARCHAR(50) PRIMARY KEY,
    shipment_id VARCHAR(50) NOT NULL REFERENCES shipments (shipment_id) ON DELETE CASCADE,
    status VARCHAR(30) NOT NULL,
    description TEXT,
    location TEXT,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_shipment_events_shipment
    ON shipment_events (shipment_id, occurred_at);

-- V6.2__add_shipment_items.sql
CREATE TABLE shipment_items (
    shipment_id VARCHAR(50) NOT NULL REFERENCES shipments (shipment_id) ON DELETE CASCADE,
    order_id VARCHAR(50) NOT NULL,
    sku_id VARCHAR(50) NOT NULL,
    qty INT NOT NULL CHECK (qty > 0),
    PRIMARY KEY (shipment_id, sku_id)
);

CREATE INDEX idx_shipment_items_order_sku
    ON shipment_items (order_id, sku_id);

-- V6.3__shipment_warehouse.sql
ALTER TABLE shipments ADD COLUMN warehouse_id VARCHAR(50);
CREATE INDEX idx_shipments_warehouse ON shipments (warehouse_id);

-- V6.4__return_pickup.sql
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

-- V6.5__drop_shipping_rate_freeship_threshold.sql
-- Free-shipping thresholds are no longer supported: shipping is always charged.
ALTER TABLE shipping_rates DROP COLUMN IF EXISTS free_shipping_threshold;

-- V6.6__drop_shipping_rates.sql
-- Shipping fees are quoted live from the GHN carrier. The manual rate table is retired.
DROP TABLE IF EXISTS shipping_rates;
