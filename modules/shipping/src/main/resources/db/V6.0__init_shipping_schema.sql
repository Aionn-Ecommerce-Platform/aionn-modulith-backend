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
    last_polled_at         TIMESTAMPTZ,
    registered_at          TIMESTAMP WITH TIME ZONE,
    in_transit_at          TIMESTAMP WITH TIME ZONE,
    out_for_delivery_at    TIMESTAMP WITH TIME ZONE,
    warehouse_id           VARCHAR(50),
    shipment_type          VARCHAR(20) NOT NULL DEFAULT 'OUTBOUND',
    return_id              VARCHAR(50),
    from_full_name         VARCHAR(255),
    from_phone             VARCHAR(30),
    from_address_line      TEXT,
    from_ward_code         VARCHAR(30),
    from_district_id       VARCHAR(30),
    from_province_code     VARCHAR(30),
    CONSTRAINT chk_shipments_type CHECK (shipment_type IN ('OUTBOUND', 'RETURN'))
);
CREATE INDEX idx_shipments_order           ON shipments(order_id);
CREATE INDEX idx_shipments_merchant        ON shipments(merchant_id);
CREATE INDEX idx_shipments_user            ON shipments(user_id);
CREATE UNIQUE INDEX idx_shipments_tracking ON shipments(tracking_code) WHERE tracking_code IS NOT NULL;
CREATE INDEX idx_shipments_status          ON shipments(status);
CREATE INDEX idx_shipments_active_tracking ON shipments(status, tracking_code)
    WHERE status NOT IN ('DELIVERED','CANCELLED','RETURNED') AND tracking_code IS NOT NULL;
CREATE INDEX idx_shipments_last_polled     ON shipments(status, last_polled_at);

CREATE TABLE processed_carrier_webhooks (
    event_id     VARCHAR(150) PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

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

CREATE TABLE shipment_items (
    shipment_id VARCHAR(50) NOT NULL REFERENCES shipments (shipment_id) ON DELETE CASCADE,
    order_id VARCHAR(50) NOT NULL,
    sku_id VARCHAR(50) NOT NULL,
    qty INT NOT NULL CHECK (qty > 0),
    PRIMARY KEY (shipment_id, sku_id)
);

CREATE INDEX idx_shipment_items_order_sku
    ON shipment_items (order_id, sku_id);

CREATE INDEX idx_shipments_warehouse ON shipments (warehouse_id);

CREATE INDEX idx_shipments_return ON shipments (return_id);
