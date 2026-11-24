CREATE TABLE cod_reconciliations (
    cod_id           VARCHAR(50) PRIMARY KEY,
    order_id         VARCHAR(50) NOT NULL UNIQUE,
    shipment_id      VARCHAR(50),
    merchant_id      VARCHAR(50) NOT NULL,
    tracking_code    VARCHAR(100),
    expected_amount  NUMERIC(18,2) NOT NULL,
    collected_amount NUMERIC(18,2),
    carrier_fee      NUMERIC(18,2),
    net_amount       NUMERIC(18,2),
    currency         VARCHAR(3) NOT NULL,
    status           VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    remittance_ref   VARCHAR(100),
    note             TEXT,
    remitted_at      TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    version          BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT chk_cod_status CHECK (status IN ('PENDING','REMITTED','MISMATCH'))
);
CREATE INDEX idx_cod_reconciliations_status ON cod_reconciliations(status);
CREATE INDEX idx_cod_reconciliations_merchant ON cod_reconciliations(merchant_id);
