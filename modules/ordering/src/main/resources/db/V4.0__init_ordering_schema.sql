CREATE TABLE carts (
    cart_id      VARCHAR(50) PRIMARY KEY,
    user_id      VARCHAR(50) NOT NULL,
    voucher_code VARCHAR(50),
    version      BIGINT      NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX uq_carts_user ON carts(user_id);

CREATE TABLE cart_items (
    cart_id VARCHAR(50) NOT NULL,
    sku_id  VARCHAR(50) NOT NULL,
    qty     INT         NOT NULL,
    PRIMARY KEY (cart_id, sku_id),
    CONSTRAINT fk_cart_items_cart FOREIGN KEY (cart_id) REFERENCES carts(cart_id) ON DELETE CASCADE,
    CONSTRAINT chk_cart_items_qty CHECK (qty > 0)
);

CREATE TABLE orders (
    order_id              VARCHAR(50) PRIMARY KEY,
    parent_order_id       VARCHAR(50),
    user_id               VARCHAR(50) NOT NULL,
    merchant_id           VARCHAR(50) NOT NULL,
    proposal_id           VARCHAR(50),
    payment_method_id     VARCHAR(50),
    payment_id            VARCHAR(50),
    currency              VARCHAR(3)  NOT NULL,
    total_amount          NUMERIC(18,2),
    shipping_fee          NUMERIC(18,2),
    shipping_service      VARCHAR(20),
    address_id            VARCHAR(50),
    address_full_name     VARCHAR(255),
    address_phone         VARCHAR(30),
    address_line          TEXT,
    address_ward_code     VARCHAR(30),
    address_district_code VARCHAR(30),
    address_province_code VARCHAR(30),
    address_country_code  VARCHAR(5),
    status                VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    reason_code           VARCHAR(50),
    note                  VARCHAR(1000),
    order_sn              VARCHAR(32) NOT NULL DEFAULT (TO_CHAR(NOW() AT TIME ZONE 'UTC', 'YYMMDD') || UPPER(SUBSTRING(MD5(RANDOM()::text || CLOCK_TIMESTAMP()::text), 1, 16))),
    version               BIGINT      NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at          TIMESTAMPTZ,
    cancelled_at          TIMESTAMPTZ,
    CONSTRAINT fk_orders_parent FOREIGN KEY (parent_order_id) REFERENCES orders(order_id)
);
CREATE UNIQUE INDEX uq_orders_order_sn         ON orders(order_sn);
CREATE INDEX idx_orders_user                   ON orders(user_id);
CREATE INDEX idx_orders_merchant               ON orders(merchant_id);
CREATE INDEX idx_orders_status_created         ON orders(status, created_at);
CREATE INDEX idx_orders_parent ON orders(parent_order_id) WHERE parent_order_id IS NOT NULL;

CREATE TABLE order_items (
    order_id       VARCHAR(50) NOT NULL,
    sku_id         VARCHAR(50) NOT NULL,
    qty            INT         NOT NULL,
    unit_price     NUMERIC(18,2) NOT NULL,
    product_name   VARCHAR(500),
    image_url      TEXT,
    variant_label  VARCHAR(255),
    warehouse_id   VARCHAR(50),
    reservation_id VARCHAR(50),
    PRIMARY KEY (order_id, sku_id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders(order_id) ON DELETE CASCADE,
    CONSTRAINT chk_order_items_qty CHECK (qty > 0)
);

CREATE TABLE order_returns (
    return_id           VARCHAR(50) PRIMARY KEY,
    order_id            VARCHAR(50) NOT NULL,
    user_id             VARCHAR(50) NOT NULL,
    merchant_id         VARCHAR(50) NOT NULL,
    reason              TEXT        NOT NULL,
    evidence_url        TEXT,
    refund_amount       NUMERIC(18,2),
    refund_currency     VARCHAR(3),
    return_warehouse_id VARCHAR(50),
    item_condition      TEXT,
    rejection_reason    TEXT,
    status              VARCHAR(20) NOT NULL DEFAULT 'REQUESTED',
    version             BIGINT      NOT NULL DEFAULT 0,
    requested_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    decided_at          TIMESTAMPTZ,
      received_at         TIMESTAMPTZ,
      refund_status       VARCHAR(20) NOT NULL DEFAULT 'NOT_REQUIRED',
      refund_attempts     INTEGER     NOT NULL DEFAULT 0,
      refund_failure_reason VARCHAR(1000),
      next_refund_attempt_at TIMESTAMPTZ,
      updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_order_returns_order FOREIGN KEY (order_id) REFERENCES orders(order_id)
);
CREATE INDEX idx_order_returns_order    ON order_returns(order_id);
CREATE INDEX idx_order_returns_merchant ON order_returns(merchant_id);
CREATE INDEX idx_order_returns_status   ON order_returns(status);
CREATE UNIQUE INDEX uq_order_returns_active
    ON order_returns(order_id)
    WHERE status IN ('REQUESTED', 'APPROVED', 'ITEM_RECEIVED');
CREATE INDEX idx_order_returns_refund_retry
    ON order_returns(refund_status, next_refund_attempt_at)
    WHERE refund_status IN ('PENDING', 'FAILED');

CREATE TABLE order_return_items (
    return_id     VARCHAR(50) NOT NULL,
    sku_id        VARCHAR(50) NOT NULL,
    qty           INT         NOT NULL,
    unit_price    NUMERIC(18,2) NOT NULL,
    refund_amount NUMERIC(18,2) NOT NULL,
    PRIMARY KEY (return_id, sku_id),
    CONSTRAINT fk_return_items_return FOREIGN KEY (return_id)
        REFERENCES order_returns(return_id) ON DELETE CASCADE,
    CONSTRAINT chk_return_items_qty CHECK (qty > 0)
);

CREATE TABLE ordering_compensation_tasks (
    task_id         VARCHAR(150) PRIMARY KEY,
    task_type       VARCHAR(30)  NOT NULL,
    resource_id     VARCHAR(100),
    user_id         VARCHAR(50),
    order_id        VARCHAR(50),
    reason          VARCHAR(255) NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    attempts        INTEGER      NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    last_error      VARCHAR(1000),
    completed_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_ordering_compensation_retry
    ON ordering_compensation_tasks(status, next_attempt_at)
    WHERE status IN ('PENDING', 'FAILED');

CREATE TABLE order_placement_operations (
    user_id          VARCHAR(50)  NOT NULL,
    idempotency_key  VARCHAR(150) NOT NULL,
    request_hash     VARCHAR(64)  NOT NULL,
    order_id         VARCHAR(50)  NOT NULL,
    status           VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, idempotency_key),
    CONSTRAINT uq_order_placement_operation_order UNIQUE (order_id)
);

-- V4.1__order_price_and_return_reason.sql
ALTER TABLE order_items
    ADD COLUMN original_unit_price NUMERIC(18, 2);

ALTER TABLE order_returns
    ADD COLUMN reason_type VARCHAR(30) NOT NULL DEFAULT 'OTHER';

-- V4.2__group_checkout_parent_order.sql
-- Multi-merchant checkout stores the group id in orders.parent_order_id. The
-- group itself is a virtual aggregate (there is no parent order row), so the
-- 1:1 self-reference constraint from the original schema must be removed.
ALTER TABLE orders DROP CONSTRAINT IF EXISTS fk_orders_parent;
