package pl.rbs.reservations.reservation.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Zadania cykliczne modułu rezerwacji.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReservationJobs {

    private final ReservationService reservationService;

    @Scheduled(fixedDelayString = "${app.jobs.interval-ms:60000}", initialDelayString = "${app.jobs.interval-ms:60000}")
    public void rejectExpiredPending() {
        try {
            reservationService.rejectExpiredPending();
        } catch (RuntimeException ex) {
            log.error("Błąd zadania odrzucania przeterminowanych wniosków", ex);
        }
    }

    @Scheduled(fixedDelayString = "${app.jobs.interval-ms:60000}", initialDelayString = "${app.jobs.interval-ms:60000}")
    public void markNoShows() {
        try {
            reservationService.markNoShows();
        } catch (RuntimeException ex) {
            log.error("Błąd zadania wykrywania nieobecności (no-show)", ex);
        }
    }
}
