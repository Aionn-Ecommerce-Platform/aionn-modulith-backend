ALTER TABLE merchant_payouts DROP CONSTRAINT chk_payouts_status;

ALTER TABLE merchant_payouts
    ADD CONSTRAINT chk_payouts_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED', 'CANCELLED'));
