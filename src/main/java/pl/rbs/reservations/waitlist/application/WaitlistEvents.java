package pl.rbs.reservations.waitlist.application;

import pl.rbs.reservations.common.TimeRange;

import java.time.Instant;
import java.util.UUID;

public final class WaitlistEvents {

    private WaitlistEvents() {
    }

    /** Oczekujący dostał prawo pierwszeństwa do zwolnionego terminu. */
    public record SlotOffered(UUID entryId, UUID userId, UUID resourceId, String resourceName, TimeRange range,
                              Instant holdUntil) {
    }

    /** Wpis anulowany przez system (np. zasób wycofany z rezerwacji). */
    public record EntryCancelled(UUID entryId, UUID userId, String resourceName, TimeRange range, String reason) {
    }
}
