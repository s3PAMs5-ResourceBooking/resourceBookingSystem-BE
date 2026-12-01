package pl.rbs.reservations.waitlist.application;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.rules.ReservationContext;
import pl.rbs.reservations.reservation.rules.RuleViolation;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.testsupport.Fixtures;
import pl.rbs.reservations.waitlist.infrastructure.WaitlistRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static pl.rbs.reservations.testsupport.Fixtures.NOW;
import static pl.rbs.reservations.testsupport.Fixtures.WARSAW;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class WaitlistExclusivityRuleTest {

    private final WaitlistRepository repository = mock(WaitlistRepository.class);
    private final WaitlistExclusivityRule rule = new WaitlistExclusivityRule(repository);
    private final Resource room = Fixtures.room("Sala");
    private final CurrentUser user = Fixtures.user();
    private final TimeRange range = new TimeRange(warsaw("2026-12-07T10:00"), warsaw("2026-12-07T11:00"));

    @Test
    void slotHeldForAnotherPersonIsBlockedWithConflict() {
        when(repository.existsHeldByOthers(room.getId(), range.start(), range.end(), NOW, user.id())).thenReturn(true);

        Optional<RuleViolation> violation = rule.check(new ReservationContext(room, user, range, NOW, WARSAW));

        assertThat(violation).isPresent();
        assertThat(violation.get().code()).isEqualTo("SLOT_HELD_FOR_WAITLIST");
        assertThat(violation.get().status().value()).isEqualTo(409);
    }

    @Test
    void freeSlotPasses() {
        assertThat(rule.check(new ReservationContext(room, user, range, NOW, WARSAW))).isEmpty();
    }
}
