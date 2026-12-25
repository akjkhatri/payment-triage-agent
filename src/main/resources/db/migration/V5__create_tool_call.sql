-- Every call the AI model makes to one of our tools, recorded before it runs.
-- A call to a tool that does not exist fails earlier and is only in the application log.
CREATE TABLE tool_call (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    at          timestamptz   NOT NULL,
    -- The same for all calls made while answering one question
    question_id uuid          NOT NULL,
    username    varchar(100)  NOT NULL,
    tool        varchar(100)  NOT NULL,
    -- Written by the AI model, so treat it as untrusted. Card numbers are masked.
    arguments   varchar(2000) NOT NULL
);

CREATE INDEX tool_call_question_idx ON tool_call (question_id);

CREATE OR REPLACE FUNCTION reject_audit_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% is append-only', TG_TABLE_NAME;
END;
$$;

CREATE TRIGGER tool_call_append_only
    BEFORE UPDATE OR DELETE ON tool_call
    FOR EACH ROW EXECUTE FUNCTION reject_audit_change();
