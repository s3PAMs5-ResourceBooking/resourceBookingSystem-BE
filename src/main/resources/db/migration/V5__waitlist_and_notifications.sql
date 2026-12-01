-- Etap 6: lista oczekujących (ADR-006) i powiadomienia in-app.

CREATE TABLE waitlist_entry (
    id                       UUID PRIMARY KEY,
    resource_id              UUID        NOT NULL REFERENCES resource (id),
    user_id                  UUID        NOT NULL REFERENCES app_user (id),
    start_at                 TIMESTAMPTZ NOT NULL,
    end_at                   TIMESTAMPTZ NOT NULL,
    status                   VARCHAR(16) NOT NULL
        CHECK (status IN ('WAITING', 'NOTIFIED', 'FULFILLED', 'EXPIRED', 'CANCELLED')),
    notified_at              TIMESTAMPTZ,
    -- koniec okna wyłączności: do tej chwili termin jest zarezerwowany wyłącznie dla tej osoby
    expires_at               TIMESTAMPTZ,
    fulfilled_reservation_id UUID REFERENCES reservation (id),
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT waitlist_time_order CHECK (end_at > start_at)
);

-- kolejka FIFO per zasób (ORDER BY created_at ... FOR UPDATE SKIP LOCKED)
CREATE INDEX idx_waitlist_queue ON waitlist_entry (resource_id, status, created_at);
CREATE INDEX idx_waitlist_user ON waitlist_entry (user_id, created_at);
CREATE INDEX idx_waitlist_holds ON waitlist_entry (status, expires_at) WHERE status = 'NOTIFIED';
-- ta sama osoba nie zapisze się dwa razy na ten sam termin
CREATE UNIQUE INDEX uq_waitlist_active_entry ON waitlist_entry (resource_id, user_id, start_at, end_at)
    WHERE status IN ('WAITING', 'NOTIFIED');

CREATE TABLE notification (
    id            UUID PRIMARY KEY,
    user_id       UUID         NOT NULL REFERENCES app_user (id),
    category      VARCHAR(64)  NOT NULL, -- np. RESERVATION_APPROVED, WAITLIST_SLOT_AVAILABLE
    title         VARCHAR(200) NOT NULL,
    body          TEXT         NOT NULL,
    link          VARCHAR(500),
    email_sent_at TIMESTAMPTZ,
    read_at       TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_notification_user ON notification (user_id, created_at DESC);
CREATE INDEX idx_notification_unread ON notification (user_id) WHERE read_at IS NULL;
