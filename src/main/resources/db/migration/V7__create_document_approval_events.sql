-- HU-35: registro solo de adición de los eventos del flujo de aprobación (fuente del historial de HU-41).
CREATE TABLE IF NOT EXISTS document_approval_events (
    id                 BIGSERIAL PRIMARY KEY,
    document_id        BIGINT      NOT NULL,
    cycle_number       INT         NOT NULL,
    event_type         VARCHAR(30) NOT NULL,
    user_id            BIGINT      NOT NULL,
    comment            TEXT        NULL,
    file_hash_at_event VARCHAR(64) NULL,
    created_at         TIMESTAMP   NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_document_approval_events_document FOREIGN KEY (document_id) REFERENCES documents (id),
    CONSTRAINT fk_document_approval_events_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_document_approval_events_cycle_number CHECK (cycle_number >= 1),
    CONSTRAINT ck_document_approval_events_event_type
        CHECK (event_type IN ('SUBMITTED', 'RETURNED', 'APPROVED', 'ARCHIVED', 'METADATA_CHANGED'))
);

CREATE INDEX IF NOT EXISTS idx_document_approval_events_document_id
    ON document_approval_events (document_id);
CREATE INDEX IF NOT EXISTS idx_document_approval_events_event_type
    ON document_approval_events (event_type);
CREATE INDEX IF NOT EXISTS idx_document_approval_events_document_id_cycle_number
    ON document_approval_events (document_id, cycle_number);
