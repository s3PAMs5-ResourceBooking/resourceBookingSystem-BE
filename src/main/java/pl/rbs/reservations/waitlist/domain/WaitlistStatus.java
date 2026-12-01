package pl.rbs.reservations.waitlist.domain;

import java.util.Set;

public enum WaitlistStatus {
    /** W kolejce. */
    WAITING,
    /** Powiadomiony — trwa okno wyłączności. */
    NOTIFIED,
    /** Zarezerwował termin. */
    FULFILLED,
    /** Okno wyłączności minęło albo termin już się rozpoczął. */
    EXPIRED,
    /** Zrezygnował. */
    CANCELLED;

    public static final Set<WaitlistStatus> ACTIVE = Set.of(WAITING, NOTIFIED);
}
