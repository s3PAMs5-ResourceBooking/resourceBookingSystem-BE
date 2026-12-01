package pl.rbs.reservations.reservation.domain;

import java.util.Set;

public enum ReservationStatus {
    /** Oczekuje na decyzję administratora — blokuje termin. */
    PENDING,
    /** Potwierdzona — blokuje termin. */
    APPROVED,
    REJECTED,
    CANCELLED,
    /** Nikt nie potwierdził obecności (check-in) w oknie tolerancji — termin zwolniony. */
    NO_SHOW;

    /** Statusy objęte więzami wykluczenia (zajmują termin). */
    public static final Set<ReservationStatus> ACTIVE = Set.of(PENDING, APPROVED);

    public boolean isActive() {
        return ACTIVE.contains(this);
    }
}
