package pl.rbs.reservations.reservation.application;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.common.GlobalExceptionHandler;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.infrastructure.ReservationRepository;

import java.util.Map;

/**
 * Zapis rezerwacji z natychmiastowym {@code flush}, aby naruszenie więzów EXCLUDE (wyścig
 * współbieżnych żądań, HS-01) zamienić na czytelny błąd 409 jeszcze wewnątrz serwisu.
 */
@Component
@RequiredArgsConstructor
public class ReservationPersister {

    private final ReservationRepository repository;

    public Reservation saveAndCheck(Reservation reservation) {
        try {
            return repository.saveAndFlush(reservation);
        } catch (DataIntegrityViolationException ex) {
            if (GlobalExceptionHandler.isExclusionViolation(ex)) {
                throw conflict();
            }
            throw ex;
        }
    }

    public static ApiException conflict() {
        return new ApiException(HttpStatus.CONFLICT, ErrorCodes.RESERVATION_CONFLICT, "Termin jest już zajęty",
                "Zasób jest zarezerwowany w wybranym przedziale czasu. Możesz zapisać się na listę oczekujących.",
                Map.of("waitlistAvailable", true));
    }
}
