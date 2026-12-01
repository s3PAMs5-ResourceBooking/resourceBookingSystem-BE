-- Potwierdzanie obecności (check-in) i wykrywanie „rezerwacji widmo” (no-show).
-- Rezerwacja wymagająca check-in, której nikt nie potwierdził do końca okna tolerancji,
-- dostaje status NO_SHOW. Więzy EXCLUDE obejmują tylko PENDING/APPROVED, więc NO_SHOW
-- natychmiast zwalnia pozostały czas terminu (np. dla listy oczekujących).

ALTER TABLE resource ADD COLUMN check_in_required BOOLEAN NOT NULL DEFAULT FALSE;

-- Wymóg check-in kopiowany z zasobu w chwili rezerwacji: włączenie go na zasobie
-- nie zmienia historii (stare rezerwacje nie staną się nagle „no-show”).
ALTER TABLE reservation ADD COLUMN check_in_required BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE reservation ADD COLUMN checked_in_at TIMESTAMPTZ;

ALTER TABLE reservation DROP CONSTRAINT reservation_status_check;
ALTER TABLE reservation ADD CONSTRAINT reservation_status_check
    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED', 'NO_SHOW'));

-- zadanie cykliczne szuka zatwierdzonych rezerwacji czekających na potwierdzenie obecności
CREATE INDEX idx_reservation_awaiting_check_in ON reservation (start_at)
    WHERE status = 'APPROVED' AND check_in_required AND checked_in_at IS NULL;
