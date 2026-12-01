-- Etap 2: typy zasobów z dynamicznym schematem cech (ADR-004).
-- attribute_schema: tablica definicji {key, label, type, required, allowedValues, min, max}.

CREATE TABLE resource_type (
    id               UUID PRIMARY KEY,
    code             VARCHAR(32)  NOT NULL UNIQUE,
    name             VARCHAR(100) NOT NULL,
    description      TEXT,
    attribute_schema JSONB        NOT NULL DEFAULT '[]',
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT resource_type_schema_is_array CHECK (jsonb_typeof(attribute_schema) = 'array')
);
