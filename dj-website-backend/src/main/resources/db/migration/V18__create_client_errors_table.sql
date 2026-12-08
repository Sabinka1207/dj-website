CREATE TABLE client_errors (
    id               BIGSERIAL    PRIMARY KEY,
    fingerprint      VARCHAR(255) NOT NULL UNIQUE,
    status           VARCHAR(50)  NOT NULL DEFAULT 'NEW',

    -- error identity
    error_name       VARCHAR(255) NOT NULL DEFAULT '',
    error_message    TEXT         NOT NULL DEFAULT '',
    error_kind       VARCHAR(100) NOT NULL DEFAULT '',
    severity         VARCHAR(50)  NOT NULL DEFAULT '',
    summary          TEXT         NOT NULL DEFAULT '',
    possible_cause   TEXT         NOT NULL DEFAULT '',
    action           VARCHAR(255) NOT NULL DEFAULT '',
    source_file      TEXT         NOT NULL DEFAULT '',
    stack_trace      TEXT,

    -- occurrence stats
    first_seen       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    last_seen        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    occurrence_count INT          NOT NULL DEFAULT 1,

    -- context from most recent occurrence
    url              TEXT         NOT NULL DEFAULT '',
    app_version      VARCHAR(100) NOT NULL DEFAULT '',
    git_commit       VARCHAR(100) NOT NULL DEFAULT '',
    app_env          VARCHAR(50)  NOT NULL DEFAULT '',
    browser_name     VARCHAR(100) NOT NULL DEFAULT '',
    browser_version  VARCHAR(100) NOT NULL DEFAULT '',
    os               VARCHAR(100) NOT NULL DEFAULT '',
    device_type      VARCHAR(50)  NOT NULL DEFAULT '',
    language         VARCHAR(20)  NOT NULL DEFAULT '',
    timezone         VARCHAR(100) NOT NULL DEFAULT '',
    is_likely_bot    BOOLEAN      NOT NULL DEFAULT FALSE,
    bot_confidence   VARCHAR(20)  NOT NULL DEFAULT '',
    session_id       VARCHAR(255) NOT NULL DEFAULT '',
    auth_state       VARCHAR(50)  NOT NULL DEFAULT '',
    breadcrumbs_json TEXT,

    -- admin notes
    notes            TEXT,

    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_client_errors_status       ON client_errors(status);
CREATE INDEX idx_client_errors_severity     ON client_errors(severity);
CREATE INDEX idx_client_errors_last_seen    ON client_errors(last_seen DESC);
CREATE INDEX idx_client_errors_first_seen   ON client_errors(first_seen DESC);

ALTER TABLE client_errors ENABLE ROW LEVEL SECURITY;
