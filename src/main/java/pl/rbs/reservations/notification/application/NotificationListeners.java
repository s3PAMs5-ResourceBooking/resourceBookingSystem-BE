package pl.rbs.reservations.notification.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import pl.rbs.reservations.notification.application.NotificationService.NotificationMessage;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCancelled;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCreated;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationDecided;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationNoShow;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationRescheduled;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationSnapshot;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.reservation.series.SeriesService.SeriesCreated;
import pl.rbs.reservations.waitlist.application.WaitlistEvents.EntryCancelled;
import pl.rbs.reservations.waitlist.application.WaitlistEvents.SlotOffered;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Powiadomienia wysyłane dopiero po zatwierdzeniu transakcji (nie informujemy o zmianach wycofanych)
 * i asynchronicznie (SMTP nie spowalnia odpowiedzi API).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationListeners {

    private final NotificationService notificationService;
    private final NotificationMessages messages;
    private final AdminNotifier adminNotifier;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(ReservationCreated event) {
        send(event.reservation().userId(), messages.created(event));
        notifyAdminsIfPending(event.reservation(), false);
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(ReservationDecided event) {
        send(event.reservation().userId(), Optional.of(messages.decided(event)));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(ReservationCancelled event) {
        send(event.reservation().userId(), messages.cancelled(event));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(ReservationRescheduled event) {
        send(event.reservation().userId(), messages.rescheduled(event));
        notifyAdminsIfPending(event.reservation(), true);
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(SeriesCreated event) {
        send(event.userId(), Optional.of(messages.seriesCreated(event)));
        if (event.status() == ReservationStatus.PENDING) {
            notifyAdmins(() -> messages.seriesApprovalRequested(event, adminNotifier.displayName(event.userId())),
                    event.userId());
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(SlotOffered event) {
        send(event.userId(), Optional.of(messages.slotOffered(event)));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(ReservationNoShow event) {
        send(event.reservation().userId(), Optional.of(messages.noShow(event)));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(EntryCancelled event) {
        send(event.userId(), Optional.of(messages.waitlistCancelled(event)));
    }

    void notifyAdminsIfPending(ReservationSnapshot reservation, boolean rescheduled) {
        if (reservation.status() != ReservationStatus.PENDING) {
            return;
        }
        notifyAdmins(() -> messages.approvalRequested(reservation, adminNotifier.displayName(reservation.userId()),
                rescheduled), reservation.userId());
    }

    /** Budowa treści też w {@code try}: odczyt danych autora może się nie udać. */
    void notifyAdmins(Supplier<NotificationMessage> message, UUID requesterId) {
        try {
            adminNotifier.notifyAdmins(message.get(), requesterId);
        } catch (RuntimeException ex) {
            log.error("Nie udało się powiadomić administratorów o wniosku użytkownika {}", requesterId, ex);
        }
    }

    void send(UUID userId, Optional<NotificationMessage> message) {
        message.ifPresent(m -> {
            try {
                notificationService.notify(userId, m);
            } catch (RuntimeException ex) {
                log.error("Nie udało się utworzyć powiadomienia {} dla {}", m.category(), userId, ex);
            }
        });
    }
}
