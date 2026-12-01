package pl.rbs.reservations.notification.application;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.notification.application.NotificationService.NotificationMessage;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCreated;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationRescheduled;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationSnapshot;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.reservation.series.SeriesService.SeriesCreated;
import pl.rbs.reservations.testsupport.Fixtures;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class NotificationListenersTest {

    private final NotificationService notifications = mock(NotificationService.class);
    private final AdminNotifier adminNotifier = mock(AdminNotifier.class);
    private final NotificationListeners listeners = new NotificationListeners(notifications,
            new NotificationMessages(Fixtures.properties()), adminNotifier);

    private final UUID requester = UUID.randomUUID();
    private final TimeRange range = new TimeRange(warsaw("2026-12-07T10:00"), warsaw("2026-12-07T12:00"));

    @Test
    void pendingRequestNotifiesRequesterAndAdmins() {
        when(adminNotifier.displayName(requester)).thenReturn("Jan Testowy (jan@test.local)");

        listeners.on(new ReservationCreated(snapshot(ReservationStatus.PENDING)));

        verify(notifications).notify(eq(requester), any());
        ArgumentCaptor<NotificationMessage> captor = ArgumentCaptor.forClass(NotificationMessage.class);
        verify(adminNotifier).notifyAdmins(captor.capture(), eq(requester));
        assertThat(captor.getValue().category()).isEqualTo("APPROVAL_REQUESTED");
        assertThat(captor.getValue().title()).isEqualTo("Nowy wniosek do akceptacji");
        assertThat(captor.getValue().body()).startsWith("Jan Testowy (jan@test.local)").contains("Sala A-244");
        assertThat(captor.getValue().link()).isEqualTo("/admin/reservations?status=PENDING");
    }

    @Test
    void approvedReservationDoesNotBotherAdmins() {
        listeners.on(new ReservationCreated(snapshot(ReservationStatus.APPROVED)));

        verify(adminNotifier, never()).notifyAdmins(any(), any());
        verify(notifications, never()).notify(any(), any());
    }

    @Test
    void rescheduleBackToPendingNotifiesAdmins() {
        when(adminNotifier.displayName(requester)).thenReturn("Jan");

        listeners.on(new ReservationRescheduled(snapshot(ReservationStatus.PENDING), range));

        ArgumentCaptor<NotificationMessage> captor = ArgumentCaptor.forClass(NotificationMessage.class);
        verify(adminNotifier).notifyAdmins(captor.capture(), eq(requester));
        assertThat(captor.getValue().title()).isEqualTo("Zmieniony termin rezerwacji do akceptacji");
    }

    @Test
    void pendingSeriesProducesSingleAdminNotification() {
        when(adminNotifier.displayName(requester)).thenReturn("Jan");

        listeners.on(new SeriesCreated(UUID.randomUUID(), requester, "Lab 3", 15, ReservationStatus.PENDING));

        ArgumentCaptor<NotificationMessage> captor = ArgumentCaptor.forClass(NotificationMessage.class);
        verify(adminNotifier).notifyAdmins(captor.capture(), eq(requester));
        assertThat(captor.getValue().title()).isEqualTo("Nowa seria do akceptacji");
        assertThat(captor.getValue().body()).contains("15").contains("Lab 3");
    }

    @Test
    void approvedSeriesDoesNotNotifyAdmins() {
        listeners.on(new SeriesCreated(UUID.randomUUID(), requester, "Lab 3", 15, ReservationStatus.APPROVED));

        verify(adminNotifier, never()).notifyAdmins(any(), any());
    }

    @Test
    void failureWhileReadingRequesterIsSwallowedAndRequesterStillNotified() {
        when(adminNotifier.displayName(any())).thenThrow(new IllegalStateException("db down"));

        assertThatCode(() -> listeners.on(new ReservationCreated(snapshot(ReservationStatus.PENDING))))
                .doesNotThrowAnyException();
        verify(notifications).notify(eq(requester), any());
    }

    @Test
    void failureWhileNotifyingAdminsIsSwallowed() {
        when(adminNotifier.displayName(any())).thenReturn("Jan");
        when(adminNotifier.notifyAdmins(any(), any())).thenThrow(new IllegalStateException("smtp"));

        assertThatCode(() -> listeners.on(new ReservationCreated(snapshot(ReservationStatus.PENDING))))
                .doesNotThrowAnyException();
    }

    private ReservationSnapshot snapshot(ReservationStatus status) {
        return new ReservationSnapshot(UUID.randomUUID(), UUID.randomUUID(), "Sala A-244", requester, "Zajęcia",
                range, status);
    }
}
