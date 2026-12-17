CREATE TABLE IF NOT EXISTS events (
    id              UUID         PRIMARY KEY,
    organizer_id    UUID         NOT NULL,
    name            VARCHAR(200) NOT NULL,
    description     TEXT,
    location        VARCHAR(300) NOT NULL,
    event_date_time TIMESTAMPTZ  NOT NULL,
    status          VARCHAR(32)  NOT NULL DEFAULT 'ACTIVE',
    version         BIGINT       NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_events_status CHECK (status IN ('ACTIVE', 'CANCELLED'))
);

CREATE INDEX IF NOT EXISTS idx_events_organizer_date
    ON events (organizer_id, event_date_time DESC);

CREATE INDEX IF NOT EXISTS idx_events_organizer_status
    ON events (organizer_id, status);
