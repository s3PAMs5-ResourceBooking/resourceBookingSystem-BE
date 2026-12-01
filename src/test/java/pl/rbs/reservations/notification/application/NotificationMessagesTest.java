package pl.rbs.reservations.notification.application;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.notification.application.NotificationService.NotificationMessage;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCancelled;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCreated;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationDecided;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationNoShow;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationSnapshot;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.reservation.series.SeriesService.SeriesCreated;
import pl.rbs.reservations.testsupport.Fixtures;
import pl.rbs.reservations.waitlist.application.WaitlistEvents.EntryCancelled;
import pl.rbs.reservations.waitlist.application.WaitlistEvents.SlotOffered;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class NotificationMessagesTest {

    private final NotificationMessages messages = new NotificationMessages(Fixtures.properties());
    private final TimeRange range = new TimeRange(warsaw("2026-12-07T10:00"), warsaw("2026-12-07T12:00"));

    @Test
    void timesAreShownInLocalZone() {
        assertThat(messages.format(range)).isEqualTo("7 grudnia 2026, 10:00 – 12:00");
    }

    @Test
    void multiDayRangeShowsFullEndDate() {
        TimeRange twoDays = new TimeRange(warsaw("2026-12-07T10:00"), warsaw("2026-12-08T09:00"));

        assertThat(messages.format(twoDays)).isEqualTo("7 grudnia 2026, 10:00 – 8 grudnia 2026, 09:00");
    }

    @Test
    void onlyPendingCreationProducesNotification() {
        assertThat(messages.created(new ReservationCreated(snapshot(ReservationStatus.APPROVED)))).isEmpty();
        assertThat(messages.created(new ReservationCreated(snapshot(ReservationStatus.PENDING))))
                .get().extracting(NotificationMessage::category).isEqualTo("RESERVATION_PENDING");
    }

    @Test
    void rejectionIncludesReasonAndAutomaticFlag() {
        NotificationMessage auto = messages.decided(new ReservationDecided(snapshot(ReservationStatus.REJECTED), false,
                "Wniosek nie został rozpatrzony", null));
        NotificationMessage manual = messages.decided(new ReservationDecided(snapshot(ReservationStatus.REJECTED),
                false, "Awaria sprzętu", UUID.randomUUID()));

        assertThat(auto.body()).contains("automatycznie").contains("Wniosek nie został rozpatrzony");
        assertThat(manual.body()).contains("przez administratora").contains("Awaria sprzętu");
        assertThat(manual.category()).isEqualTo("RESERVATION_REJECTED");
    }

    @Test
    void approvalMessage() {
        NotificationMessage message = messages.decided(new ReservationDecided(snapshot(ReservationStatus.APPROVED),
                true, null, UUID.randomUUID()));

        assertThat(message.title()).isEqualTo("Rezerwacja zatwierdzona");
        assertThat(message.body()).contains("Sala A-244").contains("Zajęcia");
        assertThat(message.link()).startsWith("/reservations/");
    }

    @Test
    void ownCancellationIsNotNotified() {
        ReservationSnapshot r = snapshot(ReservationStatus.CANCELLED);

        assertThat(messages.cancelled(new ReservationCancelled(r, r.userId(), false, null))).isEmpty();
        assertThat(messages.cancelled(new ReservationCancelled(r, UUID.randomUUID(), true, null))).isPresent();
    }

    @Test
    void cancellationByAdminCarriesReason() {
        ReservationSnapshot r = snapshot(ReservationStatus.CANCELLED);

        NotificationMessage message = messages.cancelled(new ReservationCancelled(r, UUID.randomUUID(), true,
                "Zasób wycofany z rezerwacji.")).orElseThrow();

        assertThat(message.body()).endsWith("\nPowód: Zasób wycofany z rezerwacji.");
    }

    @Test
    void noShowMessage() {
        NotificationMessage message = messages.noShow(new ReservationNoShow(snapshot(ReservationStatus.NO_SHOW)));

        assertThat(message.category()).isEqualTo("RESERVATION_NO_SHOW");
        assertThat(message.body()).contains("check-in").contains("Sala A-244");
    }

    @Test
    void waitlistCancellationMessage() {
        NotificationMessage message = messages.waitlistCancelled(new EntryCancelled(UUID.randomUUID(),
                UUID.randomUUID(), "Aula A-244", range, "Zasób wycofany."));

        assertThat(message.category()).isEqualTo("WAITLIST_CANCELLED");
        assertThat(message.body()).contains("Aula A-244").contains("7 grudnia 2026").endsWith("Powód: Zasób wycofany.");
    }

    @Test
    void waitlistOfferShowsDeadline() {
        NotificationMessage message = messages.slotOffered(new SlotOffered(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), "Sala A-244", range, warsaw("2026-11-30T10:30")));

        assertThat(message.category()).isEqualTo("WAITLIST_SLOT_AVAILABLE");
        assertThat(message.body()).contains("30 listopada 2026, 10:30");
    }

    @Test
    void seriesMessage() {
        NotificationMessage message = messages.seriesCreated(new SeriesCreated(UUID.randomUUID(), UUID.randomUUID(),
                "Lab 3", 15, ReservationStatus.PENDING));

        assertThat(message.body()).contains("15").contains("czeka na akceptację");
    }

    private ReservationSnapshot snapshot(ReservationStatus status) {
        return new ReservationSnapshot(UUID.randomUUID(), UUID.randomUUID(), "Sala A-244", UUID.randomUUID(),
                "Zajęcia", range, status);
    }
}
