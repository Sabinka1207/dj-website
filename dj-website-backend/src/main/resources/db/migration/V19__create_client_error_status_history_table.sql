CREATE TABLE client_error_status_history (
    id          BIGSERIAL   PRIMARY KEY,
    incident_id BIGINT      NOT NULL REFERENCES client_errors(id) ON DELETE CASCADE,
    old_status  VARCHAR(50),
    new_status  VARCHAR(50) NOT NULL,
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    note        TEXT
);

CREATE INDEX idx_cesh_incident_id ON client_error_status_history(incident_id);

ALTER TABLE client_error_status_history ENABLE ROW LEVEL SECURITY;
