package pl.rbs.reservations.reservation.rules;

import org.springframework.stereotype.Component;
import pl.rbs.reservations.common.ApiException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Uruchamia wszystkie reguły ({@link ReservationRule}) i zbiera naruszenia, aby użytkownik
 * zobaczył od razu wszystkie powody odmowy.
 */
@Component
public class ReservationPolicyValidator {

    private final List<ReservationRule> rules;

    public ReservationPolicyValidator(List<ReservationRule> rules) {
        this.rules = List.copyOf(rules);
    }

    public List<RuleViolation> violations(ReservationContext context) {
        return rules.stream()
                .map(rule -> rule.check(context))
                .flatMap(Optional::stream)
                .toList();
    }

    /**
     * Rzuca wyjątek z kodem pierwszego naruszenia i pełną listą w polu {@code violations}.
     */
    public void validate(ReservationContext context) {
        List<RuleViolation> violations = violations(context);
        if (violations.isEmpty()) {
            return;
        }
        RuleViolation first = violations.getFirst();
        List<Map<String, String>> details = violations.stream()
                .map(v -> Map.of("code", v.code(), "message", v.message()))
                .toList();
        throw new ApiException(first.status(), first.code(), "Rezerwacja narusza reguły zasobu", first.message(),
                Map.of("violations", details));
    }
}
