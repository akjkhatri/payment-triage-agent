-- Supports the search for similar failures
CREATE INDEX payment_transaction_failures_idx
    ON payment_transaction (response_code, created_at)
    WHERE status <> 'APPROVED';
