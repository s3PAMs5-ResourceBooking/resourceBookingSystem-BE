package pl.rbs.reservations.reservation.domain;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.testsupport.Fixtures;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class ReservationCheckInTest {

    private static final Duration OPENS = Duration.ofMinutes(15);
    private static final Duration GRACE = Duration.ofMinutes(15);

    private final Instant start = warsaw("2026-12-07T10:00");
    private final Instant end = warsaw("2026-12-07T12:00");

    @Test
    void checkInRequirementIsCopiedFromResourceAtBookingTime() {
        Resource room = Fixtures.room("Sala");
        room.setCheckInRequired(true);
        Reservation reservation = reservation(room, ReservationStatus.APPROVED);

        room.setCheckInRequired(false); // późniejsza zmiana zasobu nie dotyczy istniejących rezerwacji

        assertThat(reservation.isCheckInRequired()).isTrue();
    }

    @Test
    void checkInWithinWindowIsRecorded() {
        Reservation reservation = reservation(checkInRoom(), ReservationStatus.APPROVED);
        Instant at = start.minus(Duration.ofMinutes(10));

        reservation.checkIn(at, OPENS, GRACE);

        assertThat(reservation.getCheckedInAt()).isEqualTo(at);
    }

    @Test
    void checkInTooEarlyIsRejected() {
        Reservation reservation = reservation(checkInRoom(), ReservationStatus.APPROVED);

        assertThatThrownBy(() -> reservation.checkIn(start.minus(Duration.ofMinutes(16)), OPENS, GRACE))
                .extracting("code").isEqualTo("CHECK_IN_NOT_OPEN");
    }

    @Test
    void checkInAfterGraceIsRejected() {
        Reservation reservation = reservation(checkInRoom(), ReservationStatus.APPROVED);

        assertThatThrownBy(() -> reservation.checkIn(start.plus(GRACE), OPENS, GRACE))
                .extracting("code").isEqualTo("CHECK_IN_CLOSED");
    }

    @Test
    void repeatedCheckInKeepsFirstTimestamp() {
        Reservation reservation = reservation(checkInRoom(), ReservationStatus.APPROVED);
        reservation.checkIn(start, OPENS, GRACE);

        reservation.checkIn(start.plus(Duration.ofMinutes(5)), OPENS, GRACE);

        assertThat(reservation.getCheckedInAt()).isEqualTo(start);
    }

    @Test
    void pendingReservationCannotBeCheckedIn() {
        Reservation reservation = reservation(checkInRoom(), ReservationStatus.PENDING);

        assertThatThrownBy(() -> reservation.checkIn(start, OPENS, GRACE))
                .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
    }

    @Test
    void deadlineNeverExceedsReservationEnd() {
        Reservation shortOne = Fixtures.withId(new Reservation(checkInRoom(), Fixtures.appUser(Fixtures.user()),
                new TimeRange(start, start.plus(Duration.ofMinutes(10))), "Krótka", ReservationStatus.APPROVED));

        assertThat(shortOne.checkInDeadline(GRACE)).isEqualTo(start.plus(Duration.ofMinutes(10)));
        assertThat(reservation(checkInRoom(), ReservationStatus.APPROVED).checkInDeadline(GRACE))
                .isEqualTo(start.plus(GRACE));
    }

    @Test
    void missingCheckInBecomesNoShow() {
        Reservation reservation = reservation(checkInRoom(), ReservationStatus.APPROVED);

        reservation.markNoShow();

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(reservation.getStatus().isActive()).isFalse();
    }

    @Test
    void noShowOnlyForReservationsRequiringCheckInAndNotCheckedIn() {
        Reservation withoutRequirement = reservation(Fixtures.room("Sala"), ReservationStatus.APPROVED);
        assertThatThrownBy(withoutRequirement::markNoShow).extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");

        Reservation checkedIn = reservation(checkInRoom(), ReservationStatus.APPROVED);
        checkedIn.checkIn(start, OPENS, GRACE);
        assertThatThrownBy(checkedIn::markNoShow).extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
    }

    private Reservation reservation(Resource room, ReservationStatus status) {
        return Fixtures.withId(new Reservation(room, Fixtures.appUser(Fixtures.user()), new TimeRange(start, end),
                "Zajęcia", status));
    }

    private static Resource checkInRoom() {
        Resource room = Fixtures.room("Sala A-101");
        room.setCheckInRequired(true);
        return room;
    }
}
