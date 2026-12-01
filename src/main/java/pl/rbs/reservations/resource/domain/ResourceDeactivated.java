package pl.rbs.reservations.resource.domain;

import java.util.UUID;

/**
 * Zasób wycofany z rezerwacji. Publikowane w transakcji dezaktywacji — moduły rezerwacji
 * i listy oczekujących anulują w niej przyszłe rezerwacje i wpisy.
 */
public record ResourceDeactivated(UUID resourceId, String resourceName, UUID adminId) {

    public String reason() {
        return "Zasób „" + resourceName + "” został wycofany z rezerwacji.";
    }
}
