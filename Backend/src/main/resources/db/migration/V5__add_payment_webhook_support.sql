ALTER TABLE payments
    DROP CONSTRAINT chk_payments_status;

ALTER TABLE payments
    ADD CONSTRAINT chk_payments_status
        CHECK (status IN ('PENDENTE', 'APROVADO', 'RECUSADO'));

ALTER TABLE payments
    ADD COLUMN provider_event_id VARCHAR(120),
    ADD COLUMN webhook_outcome VARCHAR(20),
    ADD COLUMN rejection_reason VARCHAR(40);

CREATE UNIQUE INDEX idx_payments_provider_event_id
    ON payments (provider_event_id)
    WHERE provider_event_id IS NOT NULL;

ALTER TABLE payments
    ADD CONSTRAINT chk_payments_webhook_outcome
        CHECK (webhook_outcome IS NULL OR webhook_outcome IN ('APROVADO', 'RECUSADO'));
