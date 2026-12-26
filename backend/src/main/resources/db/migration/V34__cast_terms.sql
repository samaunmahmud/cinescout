-- What the production has agreed with each member of the cast: what a day costs, and between which dates they can work.
-- The cast are the speaking parts read from the script each time, so the part's name is the only key they have.
CREATE TABLE cast_terms (
    id              UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id      UUID           NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    name            TEXT           NOT NULL CHECK (char_length(name) BETWEEN 1 AND 100),
    day_rate        NUMERIC(12, 2) CHECK (day_rate IS NULL OR day_rate >= 0),
    available_from  DATE,
    available_until DATE,
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT uq_cast_terms_name UNIQUE (project_id, name),
    CONSTRAINT ck_cast_terms_window CHECK (available_from IS NULL OR available_until IS NULL OR available_until >= available_from)
);

CREATE TRIGGER trg_cast_terms_updated_at BEFORE UPDATE ON cast_terms
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
