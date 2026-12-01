package pl.rbs.reservations.reservation.rules;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.rules.ReservationRules.AvailabilityWindowRule;
import pl.rbs.reservations.reservation.rules.ReservationRules.GroupAccessRule;
import pl.rbs.reservations.reservation.rules.ReservationRules.MaxDurationRule;
import pl.rbs.reservations.reservation.rules.ReservationRules.MinAdvanceRule;
import pl.rbs.reservations.reservation.rules.ReservationRules.NotInPastRule;
import pl.rbs.reservations.reservation.rules.ReservationRules.ResourceActiveRule;
import pl.rbs.reservations.resource.domain.AvailabilityWindow;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.testsupport.Fixtures;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.rbs.reservations.testsupport.Fixtures.NOW;
import static pl.rbs.reservations.testsupport.Fixtures.WARSAW;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class ReservationRulesTest {

    private final Resource room = Fixtures.room("Sala");
    private final CurrentUser student = Fixtures.user("/studenci");

    @Test
    void inactiveResourceCannotBeReserved() {
        room.setActive(false);

        assertViolation(new ResourceActiveRule().check(ctx("2026-12-07T10:00", "2026-12-07T11:00")),
                "RESOURCE_INACTIVE");
    }

    @Test
    void pastStartIsRejected() {
        // NOW = 30.11.2026 10:00 czasu polskiego
        assertViolation(new NotInPastRule().check(ctx("2026-11-30T09:00", "2026-11-30T11:00")), "RESERVATION_IN_PAST");
        assertThat(new NotInPastRule().check(ctx("2026-11-30T10:00", "2026-11-30T11:00"))).isEmpty();
    }

    @Test
    void minAdvanceIsEnforced() {
        room.setMinAdvanceMin(24 * 60);

        assertViolation(new MinAdvanceRule().check(ctx("2026-12-01T09:00", "2026-12-01T10:00")),
                "MIN_ADVANCE_VIOLATED");
        assertThat(new MinAdvanceRule().check(ctx("2026-12-01T10:00", "2026-12-01T11:00"))).isEmpty();
    }

    @Test
    void minAdvanceNotConfiguredAllowsImmediateBooking() {
        assertThat(new MinAdvanceRule().check(ctx("2026-11-30T10:05", "2026-11-30T11:00"))).isEmpty();
    }

    @Test
    void maxDurationIsEnforced() {
        room.setMaxDurationMin(120);

        assertThat(new MaxDurationRule().check(ctx("2026-12-07T10:00", "2026-12-07T12:00"))).isEmpty();
        assertViolation(new MaxDurationRule().check(ctx("2026-12-07T10:00", "2026-12-07T12:01")),
                "MAX_DURATION_EXCEEDED");
    }

    @Test
    void availabilityWindowIsEnforced() {
        room.replaceAvailabilityWindows(List.of(new AvailabilityWindow(1, LocalTime.of(8, 0), LocalTime.of(16, 0))));

        assertThat(new AvailabilityWindowRule().check(ctx("2026-12-07T08:00", "2026-12-07T16:00"))).isEmpty();
        assertViolation(new AvailabilityWindowRule().check(ctx("2026-12-07T15:00", "2026-12-07T17:00")),
                "OUTSIDE_AVAILABILITY_WINDOW");
    }

    @Test
    void groupRestrictionAppliesToUsersButNotAdmins() {
        room.replaceAllowedGroups(Set.of("/pracownicy"));
        TimeRange range = new TimeRange(warsaw("2026-12-07T10:00"), warsaw("2026-12-07T11:00"));

        assertViolation(new GroupAccessRule().check(new ReservationContext(room, student, range, NOW, WARSAW)),
                "GROUP_ACCESS_DENIED");
        assertThat(new GroupAccessRule().check(new ReservationContext(room, Fixtures.admin(), range, NOW, WARSAW)))
                .isEmpty();
        assertThat(new GroupAccessRule().check(new ReservationContext(room, Fixtures.user("/pracownicy"), range, NOW,
                WARSAW))).isEmpty();
    }

    private ReservationContext ctx(String start, String end) {
        Instant s = warsaw(start);
        Instant e = warsaw(end);
        return new ReservationContext(room, student, new TimeRange(s, e), NOW, WARSAW);
    }

    private static void assertViolation(Optional<RuleViolation> violation, String code) {
        assertThat(violation).isPresent();
        assertThat(violation.get().code()).isEqualTo(code);
    }
}
