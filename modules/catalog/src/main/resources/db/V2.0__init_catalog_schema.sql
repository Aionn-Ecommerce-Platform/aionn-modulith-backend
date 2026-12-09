CREATE TABLE merchants (
    merchant_id VARCHAR(50) PRIMARY KEY,
    owner_id    VARCHAR(50) NOT NULL,
    name        VARCHAR(150),
    logo_url    TEXT,
    description TEXT,
    status      VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    commission_rate NUMERIC(5,4) NOT NULL DEFAULT 0.05,
    stripe_account_id VARCHAR(100),
    stripe_charges_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    stripe_payouts_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    province_code VARCHAR(10),
    province_name VARCHAR(100),
    version     BIGINT      NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
-- One merchant per owner (matches MerchantService.register precondition).
CREATE UNIQUE INDEX uq_merchants_owner ON merchants(owner_id);
CREATE INDEX idx_merchants_status ON merchants(status);
CREATE INDEX idx_merchants_stripe_account ON merchants(stripe_account_id) WHERE stripe_account_id IS NOT NULL;
COMMENT ON COLUMN merchants.commission_rate IS 'Platform commission rate as decimal (0.05 = 5%)';

CREATE TABLE categories (
    category_id VARCHAR(50) PRIMARY KEY,
    parent_id   VARCHAR(50),
    name        VARCHAR(150) NOT NULL,
    slug        VARCHAR(150) NOT NULL,
    icon_url    TEXT,
    is_active   BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    deleted_at  TIMESTAMPTZ,
    CONSTRAINT fk_categories_parent FOREIGN KEY (parent_id) REFERENCES categories(category_id)
);
CREATE UNIQUE INDEX uq_categories_slug_active
    ON categories(slug)
    WHERE deleted_at IS NULL;
CREATE INDEX idx_categories_parent ON categories(parent_id);
-- Case-insensitive uniqueness within a parent for non-deleted categories
CREATE UNIQUE INDEX uq_categories_parent_name_active
    ON categories(parent_id, LOWER(name))
    WHERE deleted_at IS NULL;

CREATE TABLE brands (
    brand_id    VARCHAR(50) PRIMARY KEY,
    name        VARCHAR(150) NOT NULL,
    logo_url    TEXT,
    description TEXT,
    status      VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    version     BIGINT      NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
-- Case-insensitive uniqueness, soft-deleted brands keep their row.
CREATE UNIQUE INDEX uq_brands_name_active
    ON brands(LOWER(name))
    WHERE status <> 'DELETED';

CREATE TABLE attribute_templates (
    template_id VARCHAR(50) PRIMARY KEY,
    category_id VARCHAR(50) NOT NULL UNIQUE,
    attributes  JSONB       NOT NULL DEFAULT '{}'::jsonb,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    version     BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT fk_attribute_templates_category FOREIGN KEY (category_id) REFERENCES categories(category_id)
);

CREATE TABLE products (
    product_id     VARCHAR(50) PRIMARY KEY,
    merchant_id    VARCHAR(50) NOT NULL,
    brand_id       VARCHAR(50),
    name           VARCHAR(255) NOT NULL,
    slug           VARCHAR(300),
    category_ids   JSONB       NOT NULL DEFAULT '[]'::jsonb,
    image_list     JSONB       NOT NULL DEFAULT '[]'::jsonb,
    tags           JSONB       NOT NULL DEFAULT '[]'::jsonb,
    collection_ids JSONB       NOT NULL DEFAULT '[]'::jsonb,
    attributes     JSONB       NOT NULL DEFAULT '{}'::jsonb,
    ai_description TEXT,
    status         VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    version        BIGINT      NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_products_merchant FOREIGN KEY (merchant_id) REFERENCES merchants(merchant_id),
    CONSTRAINT fk_products_brand    FOREIGN KEY (brand_id)    REFERENCES brands(brand_id)
);
CREATE INDEX idx_products_merchant ON products(merchant_id);
CREATE INDEX idx_products_brand    ON products(brand_id);
CREATE INDEX idx_products_status   ON products(status);
-- jsonb_path_ops: queries must use the @> containment form (not ?, ?? or ?|).
CREATE INDEX idx_products_category_ids_gin ON products USING GIN (category_ids   jsonb_path_ops);
CREATE INDEX idx_products_collections_gin  ON products USING GIN (collection_ids jsonb_path_ops);
CREATE INDEX idx_products_tags_gin         ON products USING GIN (tags           jsonb_path_ops);

CREATE TABLE product_variants (
    sku_id           VARCHAR(50) PRIMARY KEY,
    product_id       VARCHAR(50) NOT NULL,
    attribute_values JSONB       NOT NULL DEFAULT '{}'::jsonb,
    price            NUMERIC(18,2),
    currency         VARCHAR(3),
    original_price   NUMERIC(18,2),
    -- Parcel characteristics used for real carrier fee quotes. All four are
    -- required before a product can be published (domain-level guard) so a
    -- checkout never falls back to a guessed parcel.
    weight_gram      INTEGER,
    length_cm        NUMERIC(8,2),
    width_cm         NUMERIC(8,2),
    height_cm        NUMERIC(8,2),
    CONSTRAINT fk_variants_product FOREIGN KEY (product_id) REFERENCES products(product_id) ON DELETE CASCADE,
    CONSTRAINT chk_variant_weight_nonneg CHECK (weight_gram IS NULL OR weight_gram > 0),
    CONSTRAINT chk_variant_dims_pos CHECK (
        (length_cm IS NULL AND width_cm IS NULL AND height_cm IS NULL)
        OR (length_cm > 0 AND width_cm > 0 AND height_cm > 0)
    )
);
CREATE INDEX idx_variants_product ON product_variants(product_id);

-- Internationalization tables for catalog (song ngữ)

CREATE TABLE product_translations (
    product_id VARCHAR(50) NOT NULL,
    locale VARCHAR(20) NOT NULL,
    name VARCHAR(255) NOT NULL,
    ai_description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (product_id, locale),
    CONSTRAINT fk_product_translations_product FOREIGN KEY (product_id) REFERENCES products(product_id) ON DELETE CASCADE
);
CREATE INDEX idx_product_translations_locale ON product_translations(locale);

CREATE TABLE category_translations (
    category_id VARCHAR(50) NOT NULL,
    locale VARCHAR(20) NOT NULL,
    name VARCHAR(150) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (category_id, locale),
    CONSTRAINT fk_category_translations_category FOREIGN KEY (category_id) REFERENCES categories(category_id) ON DELETE CASCADE
);
CREATE INDEX idx_category_translations_locale ON category_translations(locale);

CREATE TABLE brand_translations (
    brand_id VARCHAR(50) NOT NULL,
    locale VARCHAR(20) NOT NULL,
    name VARCHAR(150) NOT NULL,
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (brand_id, locale),
    CONSTRAINT fk_brand_translations_brand FOREIGN KEY (brand_id) REFERENCES brands(brand_id) ON DELETE CASCADE
);
CREATE INDEX idx_brand_translations_locale ON brand_translations(locale);

CREATE TABLE product_reviews (
    review_id                VARCHAR(50) PRIMARY KEY,
    product_id               VARCHAR(50) NOT NULL,
    user_id                  VARCHAR(50) NOT NULL,
    order_id                 VARCHAR(50),
    rating                   SMALLINT NOT NULL,
    title                    VARCHAR(200),
    content                  TEXT,
    image_urls               JSONB NOT NULL DEFAULT '[]'::jsonb,
    status                   VARCHAR(20) NOT NULL DEFAULT 'VISIBLE',
    merchant_reply           TEXT,
    merchant_replied_at      TIMESTAMPTZ,
    reported_by_merchant_id  VARCHAR(50),
    report_reason            TEXT,
    reported_at              TIMESTAMPTZ,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_reviews_product FOREIGN KEY (product_id) REFERENCES products(product_id) ON DELETE CASCADE,
    CONSTRAINT chk_reviews_rating CHECK (rating BETWEEN 1 AND 5)
);
CREATE UNIQUE INDEX uq_reviews_user_product ON product_reviews(user_id, product_id);
CREATE INDEX idx_reviews_product ON product_reviews(product_id, created_at DESC);
CREATE INDEX idx_reviews_user ON product_reviews(user_id);
CREATE INDEX idx_reviews_status ON product_reviews(status);
CREATE TABLE product_sold_counters (
    product_id  VARCHAR(50) PRIMARY KEY,
    sold_count  BIGINT      NOT NULL DEFAULT 0,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_sold_count_nonneg CHECK (sold_count >= 0)
);

CREATE INDEX idx_merchants_province ON merchants(province_code);

CREATE TABLE catalog_settings (
    key   VARCHAR(100) PRIMARY KEY,
    value VARCHAR(255) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO catalog_settings (key, value) VALUES ('default_commission_rate', '0.0500');

CREATE TABLE user_browsing_history (
    user_id         VARCHAR(50) PRIMARY KEY,
    category_ids    JSONB       NOT NULL DEFAULT '[]'::jsonb,
    brand_ids       JSONB       NOT NULL DEFAULT '[]'::jsonb,
    recent_searches JSONB       NOT NULL DEFAULT '[]'::jsonb,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);


CREATE TABLE merchant_followers (
    merchant_id VARCHAR(50) NOT NULL,
    user_id     VARCHAR(50) NOT NULL,
    followed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (merchant_id, user_id),
    CONSTRAINT fk_merchant_followers_merchant
        FOREIGN KEY (merchant_id) REFERENCES merchants(merchant_id) ON DELETE CASCADE
);

CREATE INDEX idx_merchant_followers_user ON merchant_followers(user_id);


CREATE TABLE wishlist_items (
    user_id    VARCHAR(50) NOT NULL,
    product_id VARCHAR(50) NOT NULL,
    added_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, product_id),
    CONSTRAINT fk_wishlist_product
        FOREIGN KEY (product_id) REFERENCES products(product_id) ON DELETE CASCADE
);

CREATE INDEX idx_wishlist_user_added ON wishlist_items(user_id, added_at DESC);


CREATE TABLE product_questions (
    question_id  VARCHAR(50) PRIMARY KEY,
    product_id   VARCHAR(50) NOT NULL,
    user_id      VARCHAR(50) NOT NULL,
    question     TEXT        NOT NULL,
    answer       TEXT,
    answered_by  VARCHAR(50),
    answered_at  TIMESTAMPTZ,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_product_questions_product
        FOREIGN KEY (product_id) REFERENCES products(product_id) ON DELETE CASCADE
);

CREATE INDEX idx_product_questions_product ON product_questions(product_id, created_at DESC);
CREATE INDEX idx_product_questions_user ON product_questions(user_id);


CREATE TABLE stock_alerts (
    alert_id    VARCHAR(50) PRIMARY KEY,
    user_id     VARCHAR(50) NOT NULL,
    product_id  VARCHAR(50) NOT NULL,
    sku_id      VARCHAR(50) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    notified_at TIMESTAMPTZ,
    CONSTRAINT uq_stock_alert_user_sku UNIQUE (user_id, sku_id),
    CONSTRAINT fk_stock_alert_product
        FOREIGN KEY (product_id) REFERENCES products(product_id) ON DELETE CASCADE
);

CREATE INDEX idx_stock_alerts_pending_sku ON stock_alerts(sku_id) WHERE notified_at IS NULL;


CREATE TABLE collections (
    collection_id VARCHAR(50) PRIMARY KEY,
    slug          VARCHAR(100) NOT NULL UNIQUE,
    name          VARCHAR(255) NOT NULL,
    description   TEXT,
    image_url     TEXT,
    active        BOOLEAN NOT NULL DEFAULT TRUE,
    display_order INT NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_collections_active_order ON collections(active, display_order);


CREATE EXTENSION IF NOT EXISTS unaccent;

CREATE INDEX idx_products_slug ON products(slug);

-- V2.1__add_item_level_reviews.sql
ALTER TABLE product_reviews
    ADD COLUMN sku_id VARCHAR(50);

DROP INDEX IF EXISTS uq_reviews_user_product;

CREATE UNIQUE INDEX uq_reviews_user_order_sku
    ON product_reviews (user_id, order_id, sku_id)
    WHERE order_id IS NOT NULL AND sku_id IS NOT NULL;

CREATE INDEX idx_reviews_order_sku
    ON product_reviews (order_id, sku_id);

-- V2.2__add_product_description.sql
ALTER TABLE products
    ADD COLUMN IF NOT EXISTS description TEXT;

ALTER TABLE product_translations
    ADD COLUMN IF NOT EXISTS description TEXT;

-- Existing rows only had the shared ai_description field. Keep old products
-- readable on the storefront until merchants fill in the new description.
UPDATE products
   SET description = ai_description
 WHERE description IS NULL
   AND ai_description IS NOT NULL;

UPDATE product_translations
   SET description = ai_description
 WHERE description IS NULL
   AND ai_description IS NOT NULL;

-- V2.3__product_soft_delete.sql
ALTER TABLE products
    ADD COLUMN IF NOT EXISTS deleted_from_status VARCHAR(20);

ALTER TABLE products
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;

-- V2.5__merchant_onboarding_fields.sql
-- Seller onboarding now collects business identity and pickup information in
-- addition to the shop name.

ALTER TABLE merchants
    ADD COLUMN business_type VARCHAR(20) NOT NULL DEFAULT 'INDIVIDUAL',
    ADD COLUMN tax_code VARCHAR(50),
    ADD COLUMN pickup_address TEXT,
    ADD COLUMN contact_phone VARCHAR(30),
    ADD COLUMN seller_terms_accepted_at TIMESTAMPTZ;
