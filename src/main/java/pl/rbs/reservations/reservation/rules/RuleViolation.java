package pl.rbs.reservations.reservation.rules;

import org.springframework.http.HttpStatus;

/**
 * Naruszenie reguły rezerwacji.
 */
public record RuleViolation(String code, String message, HttpStatus status) {

    public static RuleViolation unprocessable(String code, String message) {
        return new RuleViolation(code, message, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    public static RuleViolation conflict(String code, String message) {
        return new RuleViolation(code, message, HttpStatus.CONFLICT);
    }
}
