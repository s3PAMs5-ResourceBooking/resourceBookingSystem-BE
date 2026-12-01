-- Etap 4: rezerwacje i serie rezerwacji (ADR-001).
-- btree_gist pozwala łączyć w jednym indeksie GiST równość (resource_id) i nakładanie zakresów (&&).
CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE reservation_series (
    id             UUID PRIMARY KEY,
    user_id        UUID         NOT NULL REFERENCES app_user (id),
    resource_id    UUID         NOT NULL REFERENCES resource (id),
    rrule          TEXT         NOT NULL, -- RFC 5545, np. FREQ=WEEKLY;BYDAY=MO;COUNT=15
    first_start_at TIMESTAMPTZ  NOT NULL,
    duration_min   INTEGER      NOT NULL CHECK (duration_min > 0),
    time_zone      VARCHAR(64)  NOT NULL, -- strefa rozwijania reguły (zmiana czasu letni/zimowy)
    title          VARCHAR(200) NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    cancelled_at   TIMESTAMPTZ
);

CREATE INDEX idx_reservation_series_user ON reservation_series (user_id);

CREATE TABLE reservation (
    id            UUID PRIMARY KEY,
    resource_id   UUID         NOT NULL REFERENCES resource (id),
    user_id       UUID         NOT NULL REFERENCES app_user (id),
    series_id     UUID REFERENCES reservation_series (id),
    start_at      TIMESTAMPTZ  NOT NULL,
    end_at        TIMESTAMPTZ  NOT NULL,
    title         VARCHAR(200) NOT NULL,
    status        VARCHAR(16)  NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    version       INTEGER      NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_at    TIMESTAMPTZ,
    decided_by    UUID REFERENCES app_user (id),
    reject_reason TEXT,
    cancelled_at  TIMESTAMPTZ,
    cancelled_by  UUID REFERENCES app_user (id),
    CONSTRAINT reservation_time_order CHECK (end_at > start_at),
    -- Gwarancja braku kolizji na poziomie bazy: dwie aktywne rezerwacje tego samego zasobu
    -- nie mogą mieć nakładających się przedziałów [start_at, end_at). Naruszenie = SQLSTATE 23P01.
    CONSTRAINT reservation_no_overlap EXCLUDE USING gist (
        resource_id WITH =,
        tstzrange(start_at, end_at) WITH &&
    ) WHERE (status IN ('PENDING', 'APPROVED'))
);

CREATE INDEX idx_reservation_user_start ON reservation (user_id, start_at);
CREATE INDEX idx_reservation_resource_start ON reservation (resource_id, start_at);
CREATE INDEX idx_reservation_status_start ON reservation (status, start_at);
CREATE INDEX idx_reservation_series ON reservation (series_id) WHERE series_id IS NOT NULL;
