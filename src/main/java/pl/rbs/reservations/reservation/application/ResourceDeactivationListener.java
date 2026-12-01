package pl.rbs.reservations.reservation.application;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.resource.domain.ResourceDeactivated;

/**
 * Wycofanie zasobu anuluje jego przyszłe rezerwacje — synchronicznie, w transakcji dezaktywacji:
 * albo zasób jest wycofany i rezerwacje anulowane, albo nic się nie zmienia.
 */
@Component
@RequiredArgsConstructor
public class ResourceDeactivationListener {

    private final ReservationService reservationService;

    @EventListener
    public void on(ResourceDeactivated event) {
        reservationService.cancelForDeactivatedResource(event);
    }
}
