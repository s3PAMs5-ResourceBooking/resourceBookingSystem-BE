-- Etap 3: zasoby, okna dostępności, grupy uprawnione i galeria zdjęć.

CREATE TABLE resource (
    id                UUID PRIMARY KEY,
    type_id           UUID         NOT NULL REFERENCES resource_type (id),
    name              VARCHAR(150) NOT NULL,
    description       TEXT,
    location          VARCHAR(200),
    attributes        JSONB        NOT NULL DEFAULT '{}',
    requires_approval BOOLEAN      NOT NULL DEFAULT FALSE,
    max_duration_min  INTEGER CHECK (max_duration_min > 0),
    min_advance_min   INTEGER CHECK (min_advance_min >= 0),
    is_active         BOOLEAN      NOT NULL DEFAULT TRUE,
    version           INTEGER      NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT resource_attributes_is_object CHECK (jsonb_typeof(attributes) = 'object')
);

CREATE INDEX idx_resource_type ON resource (type_id);
CREATE INDEX idx_resource_active_name ON resource (is_active, name);
-- filtrowanie po cechach (attr.projector=true) operatorem @>
CREATE INDEX idx_resource_attributes ON resource USING gin (attributes jsonb_path_ops);

CREATE TABLE availability_window (
    resource_id UUID     NOT NULL REFERENCES resource (id) ON DELETE CASCADE,
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7), -- 1 = poniedziałek
    start_time  TIME     NOT NULL,
    end_time    TIME     NOT NULL,
    PRIMARY KEY (resource_id, day_of_week, start_time),
    CONSTRAINT availability_window_order CHECK (start_time < end_time)
);

CREATE TABLE resource_allowed_group (
    resource_id UUID         NOT NULL REFERENCES resource (id) ON DELETE CASCADE,
    group_path  VARCHAR(255) NOT NULL, -- np. /pracownicy
    PRIMARY KEY (resource_id, group_path)
);

CREATE TABLE resource_photo (
    id                UUID PRIMARY KEY,
    resource_id       UUID         NOT NULL REFERENCES resource (id) ON DELETE CASCADE,
    storage_path      VARCHAR(500) NOT NULL,
    content_type      VARCHAR(100) NOT NULL,
    original_filename VARCHAR(255),
    size_bytes        BIGINT       NOT NULL,
    sort_order        INTEGER      NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_resource_photo_resource ON resource_photo (resource_id, sort_order);
