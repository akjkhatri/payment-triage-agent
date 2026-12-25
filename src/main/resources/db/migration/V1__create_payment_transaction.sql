CREATE TABLE payment_transaction (
    id            varchar(20)    PRIMARY KEY,
    amount        numeric(14, 2) NOT NULL CHECK (amount > 0),
    currency      char(3)        NOT NULL,
    status        varchar(20)    NOT NULL CHECK (status IN ('APPROVED', 'DECLINED', 'TIMED_OUT')),
    -- ISO 8583 data element 39
    response_code char(2)        NOT NULL,
    -- First six and last four digits only. The check rejects a full card number.
    masked_card   varchar(19)    NOT NULL CHECK (masked_card ~ '^[0-9]{6}\*{3,9}[0-9]{4}$'),
    issuer        varchar(100)   NOT NULL,
    merchant_name varchar(100)   NOT NULL,
    -- Free text from outside the system. Treat it as untrusted.
    merchant_note varchar(500),
    created_at    timestamptz    NOT NULL,

    CONSTRAINT approved_only_with_code_00 CHECK ((status = 'APPROVED') = (response_code = '00'))
);
