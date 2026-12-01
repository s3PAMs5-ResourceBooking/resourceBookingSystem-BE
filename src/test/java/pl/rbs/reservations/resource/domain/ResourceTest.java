package pl.rbs.reservations.resource.domain;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.testsupport.Fixtures;

import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.rbs.reservations.testsupport.Fixtures.WARSAW;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class ResourceTest {

    private final Resource room = Fixtures.room("Sala A-244");

    @Test
    void resourceWithoutWindowsIsAlwaysAvailable() {
        TimeRange night = new TimeRange(warsaw("2026-12-07T23:00"), warsaw("2026-12-08T02:00"));

        assertThat(room.isWithinAvailability(night, WARSAW)).isTrue();
    }

    @Test
    void reservationMustFitInsideWindowOfThatWeekday() {
        // pon.–pt. 08:00–18:00
        room.replaceAvailabilityWindows(List.of(1, 2, 3, 4, 5).stream()
                .map(day -> new AvailabilityWindow(day, LocalTime.of(8, 0), LocalTime.of(18, 0)))
                .toList());

        // 07.12.2026 to poniedziałek
        assertThat(room.isWithinAvailability(
                new TimeRange(warsaw("2026-12-07T08:00"), warsaw("2026-12-07T18:00")), WARSAW)).isTrue();
        assertThat(room.isWithinAvailability(
                new TimeRange(warsaw("2026-12-07T07:30"), warsaw("2026-12-07T09:00")), WARSAW)).isFalse();
        assertThat(room.isWithinAvailability(
                new TimeRange(warsaw("2026-12-07T17:00"), warsaw("2026-12-07T18:30")), WARSAW)).isFalse();
        // sobota
        assertThat(room.isWithinAvailability(
                new TimeRange(warsaw("2026-12-12T10:00"), warsaw("2026-12-12T11:00")), WARSAW)).isFalse();
    }

    @Test
    void windowsAreEvaluatedInLocalTimeAlsoInSummer() {
        room.replaceAvailabilityWindows(List.of(new AvailabilityWindow(1, LocalTime.of(8, 0), LocalTime.of(10, 0))));

        // 06.07.2026 (poniedziałek, CEST = UTC+2): 08:00 lokalnie = 06:00 UTC
        assertThat(room.isWithinAvailability(
                new TimeRange(warsaw("2026-07-06T08:00"), warsaw("2026-07-06T10:00")), WARSAW)).isTrue();
    }

    @Test
    void reservationSpanningTwoDaysIsOutsideWindows() {
        room.replaceAvailabilityWindows(List.of(
                new AvailabilityWindow(1, LocalTime.of(0, 0), LocalTime.of(23, 59)),
                new AvailabilityWindow(2, LocalTime.of(0, 0), LocalTime.of(23, 59))));

        assertThat(room.isWithinAvailability(
                new TimeRange(warsaw("2026-12-07T22:00"), warsaw("2026-12-08T01:00")), WARSAW)).isFalse();
    }

    @Test
    void resourceWithoutGroupRestrictionsIsOpenForEveryone() {
        assertThat(room.isAccessibleFor(Set.of())).isTrue();
    }

    @Test
    void groupRestrictionRequiresMembershipOrSubgroup() {
        room.replaceAllowedGroups(Set.of("/pracownicy"));

        assertThat(room.isAccessibleFor(Set.of("/studenci"))).isFalse();
        assertThat(room.isAccessibleFor(Set.of("/pracownicy"))).isTrue();
        assertThat(room.isAccessibleFor(Set.of("/pracownicy/it"))).isTrue();
        assertThat(room.isAccessibleFor(Set.of("/pracownicyX"))).isFalse();
    }

    @Test
    void photosGetIncreasingSortOrder() {
        ResourcePhoto first = room.addPhoto("a.jpg", "image/jpeg", "a.jpg", 10);
        ResourcePhoto second = room.addPhoto("b.jpg", "image/jpeg", "b.jpg", 10);

        assertThat(first.getSortOrder()).isZero();
        assertThat(second.getSortOrder()).isEqualTo(1);
    }

    @Test
    void windowsOverlapOnlyOnSameDay() {
        AvailabilityWindow morning = new AvailabilityWindow(1, LocalTime.of(8, 0), LocalTime.of(12, 0));

        assertThat(morning.overlaps(new AvailabilityWindow(1, LocalTime.of(11, 0), LocalTime.of(14, 0)))).isTrue();
        assertThat(morning.overlaps(new AvailabilityWindow(1, LocalTime.of(12, 0), LocalTime.of(14, 0)))).isFalse();
        assertThat(morning.overlaps(new AvailabilityWindow(2, LocalTime.of(8, 0), LocalTime.of(12, 0)))).isFalse();
    }
}
