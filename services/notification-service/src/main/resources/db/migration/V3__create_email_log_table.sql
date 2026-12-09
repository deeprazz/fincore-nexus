CREATE TABLE email_log (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id UUID,
    recipient_email VARCHAR(255) NOT NULL,
    email_type VARCHAR(60) NOT NULL,
    subject VARCHAR(255) NOT NULL,
    masked_account VARCHAR(64),
    reference_id VARCHAR(120),
    has_attachment BOOLEAN NOT NULL DEFAULT FALSE,
    attachment_name VARCHAR(255),
    status VARCHAR(30) NOT NULL DEFAULT 'QUEUED',
    provider VARCHAR(60) NOT NULL DEFAULT 'smtp',
    error_message TEXT,
    idempotency_key VARCHAR(255),
    sent_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_email_log_created ON email_log(created_at DESC);
CREATE INDEX idx_email_log_customer ON email_log(customer_id);
CREATE INDEX idx_email_log_type ON email_log(email_type);
CREATE INDEX idx_email_log_status ON email_log(status);
