package pl.rbs.reservations.reservation.domain;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.testsupport.Fixtures;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.rbs.reservations.testsupport.Fixtures.NOW;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class ReservationTest {

    private final CurrentUser owner = Fixtures.user();
    private final TimeRange range = new TimeRange(warsaw("2026-12-07T10:00"), warsaw("2026-12-07T12:00"));

    @Test
    void pendingCanBeApproved() {
        Reservation reservation = reservation(ReservationStatus.PENDING);
        UUID admin = UUID.randomUUID();

        reservation.approve(admin, NOW);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.APPROVED);
        assertThat(reservation.getDecidedBy()).isEqualTo(admin);
        assertThat(reservation.getDecidedAt()).isEqualTo(NOW);
    }

    @Test
    void pendingCanBeRejectedWithReason() {
        Reservation reservation = reservation(ReservationStatus.PENDING);

        reservation.reject(UUID.randomUUID(), "Awaria sprzętu", NOW);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.REJECTED);
        assertThat(reservation.getRejectReason()).isEqualTo("Awaria sprzętu");
    }

    @Test
    void approvedCannotBeApprovedOrRejectedAgain() {
        Reservation reservation = reservation(ReservationStatus.APPROVED);

        assertThatThrownBy(() -> reservation.approve(UUID.randomUUID(), NOW))
                .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
        assertThatThrownBy(() -> reservation.reject(UUID.randomUUID(), "x", NOW))
                .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
    }

    @Test
    void activeReservationCanBeCancelled() {
        Reservation reservation = reservation(ReservationStatus.APPROVED);

        reservation.cancel(owner.id(), NOW);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        assertThat(reservation.getCancelledBy()).isEqualTo(owner.id());
        assertThat(reservation.getCancelledAt()).isEqualTo(NOW);
    }

    @Test
    void cancelledReservationCannotBeCancelledAgain() {
        Reservation reservation = reservation(ReservationStatus.CANCELLED);

        assertThatThrownBy(() -> reservation.cancel(owner.id(), NOW))
                .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
    }

    @Test
    void finishedReservationCannotBeCancelled() {
        Reservation reservation = reservation(ReservationStatus.APPROVED);
        Instant afterEnd = range.end().plusSeconds(1);

        assertThatThrownBy(() -> reservation.cancel(owner.id(), afterEnd))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("RESERVATION_ALREADY_FINISHED");
    }

    @Test
    void reschedulingResourceRequiringApprovalReturnsToPending() {
        Reservation reservation = reservation(ReservationStatus.APPROVED);
        TimeRange later = new TimeRange(warsaw("2026-12-07T13:00"), warsaw("2026-12-07T14:00"));

        reservation.reschedule(later, "Nowy tytuł", true, NOW);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.PENDING);
        assertThat(reservation.range()).isEqualTo(later);
        assertThat(reservation.getTitle()).isEqualTo("Nowy tytuł");
    }

    @Test
    void titleChangeKeepsApprovedStatus() {
        Reservation reservation = reservation(ReservationStatus.APPROVED);

        reservation.reschedule(range, "Inny tytuł", true, NOW);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.APPROVED);
    }

    @Test
    void activeStatuses() {
        assertThat(ReservationStatus.PENDING.isActive()).isTrue();
        assertThat(ReservationStatus.APPROVED.isActive()).isTrue();
        assertThat(ReservationStatus.REJECTED.isActive()).isFalse();
        assertThat(ReservationStatus.CANCELLED.isActive()).isFalse();
    }

    private Reservation reservation(ReservationStatus status) {
        return Fixtures.withId(new Reservation(Fixtures.room("Sala"), Fixtures.appUser(owner), range, "Zajęcia", status));
    }
}
