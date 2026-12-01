package pl.rbs.reservations.reservation.rules;

import java.util.Optional;

/**
 * Strategia walidacji rezerwacji (ADR-005). Nowa reguła = nowy komponent Springa implementujący
 * ten interfejs; {@link ReservationPolicyValidator} wykrywa ją automatycznie. Kolejność: {@code @Order}.
 */
public interface ReservationRule {

    Optional<RuleViolation> check(ReservationContext context);
}
