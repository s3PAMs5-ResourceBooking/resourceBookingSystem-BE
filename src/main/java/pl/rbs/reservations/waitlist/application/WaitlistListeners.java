package pl.rbs.reservations.waitlist.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCreated;
import pl.rbs.reservations.reservation.domain.ReservationEvents.SlotReleased;
import pl.rbs.reservations.resource.domain.ResourceDeactivated;
import pl.rbs.reservations.waitlist.application.WaitlistService.WaitlistHoldReleased;

import java.util.UUID;

/**
 * Połączenie modułu rezerwacji z listą oczekujących przez zdarzenia (bez bezpośredniej zależności).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WaitlistListeners {

    private final WaitlistService waitlistService;

    /** Zwolnienie terminu → po zatwierdzeniu transakcji, asynchronicznie, powiadom kolejkę. */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSlotReleased(SlotReleased event) {
        process(event.resourceId(), event.range());
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onHoldReleased(WaitlistHoldReleased event) {
        process(event.resourceId(), event.range());
    }

    /** Zasób wycofany — wpisy anulowane w transakcji dezaktywacji. */
    @EventListener
    public void onResourceDeactivated(ResourceDeactivated event) {
        waitlistService.cancelForDeactivatedResource(event);
    }

    /** Rezerwacja oczekującego realizuje jego wpis — synchronicznie, w transakcji rezerwacji. */
    @EventListener
    public void onReservationCreated(ReservationCreated event) {
        waitlistService.fulfil(event.reservation());
    }

    @Scheduled(fixedDelayString = "${app.jobs.interval-ms:60000}", initialDelayString = "${app.jobs.interval-ms:60000}")
    public void expireHolds() {
        try {
            waitlistService.expireHolds().forEach(released -> process(released.resourceId(), released.range()));
        } catch (RuntimeException ex) {
            log.error("Błąd zadania wygaszania okien wyłączności", ex);
        }
    }

    private void process(UUID resourceId, TimeRange range) {
        try {
            waitlistService.processRelease(resourceId, range);
        } catch (RuntimeException ex) {
            log.error("Nie udało się przetworzyć listy oczekujących dla zasobu {}", resourceId, ex);
        }
    }
}
