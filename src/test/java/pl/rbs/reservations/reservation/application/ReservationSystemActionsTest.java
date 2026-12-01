package pl.rbs.reservations.reservation.application;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import pl.rbs.reservations.audit.AuditService;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCancelled;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationNoShow;
import pl.rbs.reservations.reservation.domain.ReservationEvents.SlotReleased;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.reservation.infrastructure.ReservationRepository;
import pl.rbs.reservations.reservation.rules.ReservationPolicyValidator;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.domain.ResourceDeactivated;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.testsupport.Fixtures;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pl.rbs.reservations.testsupport.Fixtures.NOW;

/**
 * Akcje wykonywane przez system: no-show, kaskada przy wycofaniu zasobu, check-in, wpisy audytu.
 */
class ReservationSystemActionsTest {

    private final ReservationRepository repository = mock(ReservationRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final AuditService audit = mock(AuditService.class);
    private final ReservationService service = new ReservationService(repository, mock(ResourceRepository.class),
            mock(AppUserRepository.class), new ReservationPolicyValidator(List.of()),
            new ReservationPersister(repository), events, Fixtures.properties(), Fixtures.clock(), audit);

    private final Resource room = checkInRoom();

    @Test
    void missedCheckInBecomesNoShowAndFreesRemainingTime() {
        // rozpoczęła się 20 min temu, trwa jeszcze godzinę
        Reservation missed = approved(NOW.minus(Duration.ofMinutes(20)), NOW.plus(Duration.ofMinutes(60)));
        when(repository.findMissedCheckIns(NOW.minus(Duration.ofMinutes(15)), NOW)).thenReturn(List.of(missed));

        assertThat(service.markNoShows()).isEqualTo(1);

        assertThat(missed.getStatus()).isEqualTo(ReservationStatus.NO_SHOW);
        verify(events).publishEvent(any(ReservationNoShow.class));
        verify(events).publishEvent(new SlotReleased(room.getId(), new TimeRange(NOW, missed.getEndAt())));
        verify(audit).record(isNull(), eq("RESERVATION_NO_SHOW"), eq("RESERVATION"), eq(missed.getId()), anyMap());
    }

    @Test
    void alreadyFinishedNoShowReleasesNothing() {
        Reservation finished = approved(NOW.minus(Duration.ofHours(3)), NOW.minus(Duration.ofHours(1)));
        when(repository.findMissedCheckIns(any(), any())).thenReturn(List.of(finished));

        service.markNoShows();

        assertThat(finished.getStatus()).isEqualTo(ReservationStatus.NO_SHOW);
        verify(events, never()).publishEvent(any(SlotReleased.class));
    }

    @Test
    void deactivatedResourceCancelsUpcomingReservationsWithReason() {
        UUID adminId = UUID.randomUUID();
        Reservation upcoming = approved(NOW.plus(Duration.ofDays(1)), NOW.plus(Duration.ofDays(1)).plus(Duration.ofHours(1)));
        when(repository.findByResourceIdAndStatusInAndStartAtAfter(room.getId(), ReservationStatus.ACTIVE, NOW))
                .thenReturn(List.of(upcoming));
        ResourceDeactivated event = new ResourceDeactivated(room.getId(), room.getName(), adminId);

        assertThat(service.cancelForDeactivatedResource(event)).isEqualTo(1);

        assertThat(upcoming.getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        assertThat(upcoming.getCancelledBy()).isEqualTo(adminId);
        ArgumentCaptor<ReservationCancelled> captor = ArgumentCaptor.forClass(ReservationCancelled.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue().byAdmin()).isTrue();
        assertThat(captor.getValue().reason()).contains("wycofany z rezerwacji");
        verify(audit).record(eq(adminId), eq("RESERVATION_CANCELLED_RESOURCE_DEACTIVATED"), eq("RESERVATION"),
                eq(upcoming.getId()), anyMap());
        // zasób jest wycofany — nie oferujemy zwolnionych terminów liście oczekujących
        verify(events, never()).publishEvent(any(SlotReleased.class));
    }

    @Test
    void autoRejectionIsAudited() {
        Reservation pending = Fixtures.withId(new Reservation(room, Fixtures.appUser(Fixtures.user()),
                new TimeRange(NOW, NOW.plus(Duration.ofHours(1))), "x", ReservationStatus.PENDING));
        when(repository.findByStatusAndStartAtLessThanEqual(ReservationStatus.PENDING, NOW)).thenReturn(List.of(pending));

        service.rejectExpiredPending();

        verify(audit).record(isNull(), eq("RESERVATION_AUTO_REJECTED"), eq("RESERVATION"), eq(pending.getId()),
                anyMap());
    }

    @Test
    void ownerChecksInAndStrangerCannot() {
        var owner = Fixtures.user();
        Reservation reservation = Fixtures.withId(new Reservation(room, Fixtures.appUser(owner),
                new TimeRange(NOW.plus(Duration.ofMinutes(5)), NOW.plus(Duration.ofHours(1))), "x",
                ReservationStatus.APPROVED));
        when(repository.findById(reservation.getId())).thenReturn(Optional.of(reservation));

        assertThatThrownBy(() -> service.checkIn(Fixtures.user(), reservation.getId()))
                .extracting("code").isEqualTo("NOT_RESERVATION_OWNER");

        assertThat(service.checkIn(owner, reservation.getId()).getCheckedInAt()).isEqualTo(NOW);
        verify(events, never()).publishEvent(any());
        verify(audit, never()).record(any(), any(), any(), any(), anyMap());
        verify(repository, atLeastOnce()).findById(reservation.getId());
    }

    private Reservation approved(Instant start, Instant end) {
        return Fixtures.withId(new Reservation(room, Fixtures.appUser(Fixtures.user()), new TimeRange(start, end),
                "Zajęcia", ReservationStatus.APPROVED));
    }

    private static Resource checkInRoom() {
        Resource room = Fixtures.room("Sala A-101");
        room.setCheckInRequired(true);
        return room;
    }
}
