-- Lokalna kopia roli ADMIN z Keycloak, odświeżana przy każdym żądaniu z tokenem (JIT provisioning).
-- Potrzebna, aby powiadomić administratorów o nowych wnioskach bez odpytywania Keycloak Admin API.
-- Uwaga: administrator, który nie zalogował się jeszcze do aplikacji, nie jest tu widoczny.

ALTER TABLE app_user ADD COLUMN is_admin BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_app_user_admin ON app_user (id) WHERE is_admin AND NOT blocked;
