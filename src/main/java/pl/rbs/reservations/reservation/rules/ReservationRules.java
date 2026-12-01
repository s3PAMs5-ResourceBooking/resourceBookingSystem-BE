package pl.rbs.reservations.reservation.rules;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.common.ErrorCodes;

import java.time.Duration;
import java.util.Optional;

/**
 * Podstawowe reguły rezerwacji — każda jako osobna strategia.
 */
public final class ReservationRules {

    private ReservationRules() {
    }

    @Component
    @Order(0)
    public static class ResourceActiveRule implements ReservationRule {
        @Override
        public Optional<RuleViolation> check(ReservationContext ctx) {
            return ctx.resource().isActive() ? Optional.empty()
                    : Optional.of(RuleViolation.unprocessable(ErrorCodes.RESOURCE_INACTIVE,
                    "Zasób jest wycofany z rezerwacji."));
        }
    }

    @Component
    @Order(10)
    public static class NotInPastRule implements ReservationRule {
        @Override
        public Optional<RuleViolation> check(ReservationContext ctx) {
            return ctx.range().start().isBefore(ctx.now())
                    ? Optional.of(RuleViolation.unprocessable(ErrorCodes.RESERVATION_IN_PAST,
                    "Nie można rezerwować terminów w przeszłości."))
                    : Optional.empty();
        }
    }

    @Component
    @Order(20)
    public static class MinAdvanceRule implements ReservationRule {
        @Override
        public Optional<RuleViolation> check(ReservationContext ctx) {
            Duration minAdvance = ctx.resource().minAdvance();
            if (minAdvance == null || !ctx.range().start().isBefore(ctx.now().plus(minAdvance))) {
                return Optional.empty();
            }
            return Optional.of(RuleViolation.unprocessable(ErrorCodes.MIN_ADVANCE_VIOLATED,
                    "Ten zasób trzeba rezerwować z wyprzedzeniem co najmniej " + minAdvance.toMinutes() + " min."));
        }
    }

    @Component
    @Order(30)
    public static class MaxDurationRule implements ReservationRule {
        @Override
        public Optional<RuleViolation> check(ReservationContext ctx) {
            Duration max = ctx.resource().maxDuration();
            if (max == null || ctx.range().duration().compareTo(max) <= 0) {
                return Optional.empty();
            }
            return Optional.of(RuleViolation.unprocessable(ErrorCodes.MAX_DURATION_EXCEEDED,
                    "Maksymalny czas rezerwacji tego zasobu to " + max.toMinutes() + " min."));
        }
    }

    @Component
    @Order(40)
    public static class AvailabilityWindowRule implements ReservationRule {
        @Override
        public Optional<RuleViolation> check(ReservationContext ctx) {
            return ctx.resource().isWithinAvailability(ctx.range(), ctx.zone()) ? Optional.empty()
                    : Optional.of(RuleViolation.unprocessable(ErrorCodes.OUTSIDE_AVAILABILITY_WINDOW,
                    "Termin wykracza poza godziny dostępności zasobu."));
        }
    }

    @Component
    @Order(50)
    public static class GroupAccessRule implements ReservationRule {
        @Override
        public Optional<RuleViolation> check(ReservationContext ctx) {
            if (ctx.user().isAdmin() || ctx.resource().isAccessibleFor(ctx.user().groups())) {
                return Optional.empty();
            }
            return Optional.of(RuleViolation.unprocessable(ErrorCodes.GROUP_ACCESS_DENIED,
                    "Zasób jest dostępny wyłącznie dla grup: " + String.join(", ", ctx.resource().getAllowedGroups())
                            + "."));
        }
    }
}
