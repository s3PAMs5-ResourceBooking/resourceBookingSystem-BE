package pl.rbs.reservations.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Oznacza operację biznesową zapisywaną w {@code audit_log} po jej pomyślnym zakończeniu.
 * Identyfikator encji brany jest z wyniku (metoda {@code getId()}/{@code id()}) albo z pierwszego
 * argumentu typu {@code UUID}.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audited {

    /** Nazwa akcji, np. {@code RESERVATION_CREATED}. */
    String action();

    /** Typ encji, np. {@code RESERVATION}. */
    String entityType();
}
