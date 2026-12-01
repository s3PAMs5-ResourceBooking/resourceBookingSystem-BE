package pl.rbs.reservations.waitlist.application;

import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.reservation.rules.ReservationContext;
import pl.rbs.reservations.reservation.rules.ReservationRule;
import pl.rbs.reservations.reservation.rules.RuleViolation;
import pl.rbs.reservations.waitlist.infrastructure.WaitlistRepository;

import java.util.Optional;

/**
 * Egzekwuje okno wyłączności: termin zaoferowany osobie z listy oczekujących jest przez
 * {@code app.waitlist.exclusivity-minutes} niedostępny dla innych. Kolejna strategia
 * {@link ReservationRule} — dodana bez zmian w serwisie rezerwacji.
 */
@Component
@Order(60)
@RequiredArgsConstructor
public class WaitlistExclusivityRule implements ReservationRule {

    private final WaitlistRepository repository;

    @Override
    public Optional<RuleViolation> check(ReservationContext ctx) {
        boolean held = repository.existsHeldByOthers(ctx.resource().getId(), ctx.range().start(), ctx.range().end(),
                ctx.now(), ctx.user().id());
        return held
                ? Optional.of(RuleViolation.conflict(ErrorCodes.SLOT_HELD_FOR_WAITLIST,
                "Termin jest chwilowo zarezerwowany dla osoby z listy oczekujących. Spróbuj później "
                        + "lub zapisz się na listę."))
                : Optional.empty();
    }
}
