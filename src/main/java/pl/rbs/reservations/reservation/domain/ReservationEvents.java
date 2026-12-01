package pl.rbs.reservations.reservation.domain;

import pl.rbs.reservations.common.TimeRange;

import java.util.UUID;

/**
 * Zdarzenia domenowe modułu rezerwacji (Spring Application Events, ADR-003).
 * Niosą migawkę danych, aby słuchacze nie musieli czytać encji po zakończeniu transakcji.
 */
public final class ReservationEvents {

    private ReservationEvents() {
    }

    public record ReservationSnapshot(UUID reservationId, UUID resourceId, String resourceName, UUID userId,
                                      String title, TimeRange range, ReservationStatus status) {

        public static ReservationSnapshot of(Reservation reservation) {
            return new ReservationSnapshot(reservation.getId(), reservation.getResource().getId(),
                    reservation.getResource().getName(), reservation.getUser().getId(), reservation.getTitle(),
                    reservation.range(), reservation.getStatus());
        }
    }

    public record ReservationCreated(ReservationSnapshot reservation) {
    }

    /**
     * @param decidedBy {@code null} — decyzja automatyczna (wniosek nierozpatrzony przed terminem)
     */
    public record ReservationDecided(ReservationSnapshot reservation, boolean approved, String reason,
                                     UUID decidedBy) {
    }

    /**
     * @param reason powód podany przez system/administratora (np. wycofanie zasobu); może być {@code null}
     */
    public record ReservationCancelled(ReservationSnapshot reservation, UUID cancelledBy, boolean byAdmin,
                                       String reason) {
    }

    /** Nikt nie potwierdził obecności — rezerwacja przeszła w NO_SHOW. */
    public record ReservationNoShow(ReservationSnapshot reservation) {
    }

    public record ReservationRescheduled(ReservationSnapshot reservation, TimeRange previousRange) {
    }

    /**
     * Termin zasobu przestał być zajęty (anulowanie, odrzucenie, przesunięcie) — wyzwala listę oczekujących.
     */
    public record SlotReleased(UUID resourceId, TimeRange range) {
    }
}
