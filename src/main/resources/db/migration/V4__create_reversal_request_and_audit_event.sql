ALTER TABLE payment_transaction DROP CONSTRAINT payment_transaction_status_check;
ALTER TABLE payment_transaction ADD CONSTRAINT payment_transaction_status_check
    CHECK (status IN ('APPROVED', 'DECLINED', 'TIMED_OUT', 'REVERSED'));

CREATE TABLE reversal_request (
    id             uuid         PRIMARY KEY,
    transaction_id varchar(20)  NOT NULL REFERENCES payment_transaction (id),
    -- Written by the AI model, so treat it as untrusted
    reason         varchar(500) NOT NULL,
    status         varchar(20)  NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'EXPIRED')),
    requested_by   varchar(100) NOT NULL,
    requested_at   timestamptz  NOT NULL,
    expires_at     timestamptz  NOT NULL,
    decided_by     varchar(100),
    decided_at     timestamptz,

    -- Nobody approves their own request, even if the Java check is ever removed
    CONSTRAINT approved_by_someone_else
        CHECK (status <> 'APPROVED' OR (decided_by IS NOT NULL AND decided_by <> requested_by))
);

-- At most one open or approved reversal for each payment
CREATE UNIQUE INDEX reversal_request_one_active_idx
    ON reversal_request (transaction_id)
    WHERE status IN ('PENDING', 'APPROVED');

CREATE TABLE audit_event (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    at             timestamptz  NOT NULL,
    actor          varchar(100) NOT NULL,
    action         varchar(40)  NOT NULL,
    -- No foreign key: attempts on payments that do not exist are recorded too
    transaction_id varchar(100) NOT NULL,
    request_id     uuid,
    detail         varchar(500)
);

CREATE FUNCTION reject_audit_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_event is append-only';
END;
$$;

CREATE TRIGGER audit_event_append_only
    BEFORE UPDATE OR DELETE ON audit_event
    FOR EACH ROW EXECUTE FUNCTION reject_audit_change();
