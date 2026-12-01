package pl.rbs.reservations.reservation.rules;

import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.security.CurrentUser;

import java.time.Instant;
import java.time.ZoneId;

/**
 * Dane wejściowe reguł rezerwacji.
 */
public record ReservationContext(Resource resource, CurrentUser user, TimeRange range, Instant now, ZoneId zone) {
}
