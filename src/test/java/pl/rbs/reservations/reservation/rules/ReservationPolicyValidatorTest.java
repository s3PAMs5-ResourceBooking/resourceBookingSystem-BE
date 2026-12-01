package pl.rbs.reservations.reservation.rules;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.testsupport.Fixtures;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.rbs.reservations.testsupport.Fixtures.NOW;
import static pl.rbs.reservations.testsupport.Fixtures.WARSAW;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class ReservationPolicyValidatorTest {

    private final ReservationContext context = new ReservationContext(Fixtures.room("Sala"), Fixtures.user(),
            new TimeRange(warsaw("2026-12-07T10:00"), warsaw("2026-12-07T11:00")), NOW, WARSAW);

    @Test
    void passesWhenNoRuleIsViolated() {
        ReservationPolicyValidator validator = new ReservationPolicyValidator(List.of(ctx -> Optional.empty()));

        assertThatCode(() -> validator.validate(context)).doesNotThrowAnyException();
    }

    @Test
    void reportsFirstViolationAndListsAll() {
        ReservationPolicyValidator validator = new ReservationPolicyValidator(List.of(
                ctx -> Optional.of(RuleViolation.unprocessable("MAX_DURATION_EXCEEDED", "za długo")),
                ctx -> Optional.empty(),
                ctx -> Optional.of(RuleViolation.unprocessable("GROUP_ACCESS_DENIED", "grupa"))));

        assertThatThrownBy(() -> validator.validate(context))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getCode()).isEqualTo("MAX_DURATION_EXCEEDED");
                    assertThat(api.getStatus().value()).isEqualTo(422);
                    assertThat(api.getProperties().get("violations")).isEqualTo(List.of(
                            Map.of("code", "MAX_DURATION_EXCEEDED", "message", "za długo"),
                            Map.of("code", "GROUP_ACCESS_DENIED", "message", "grupa")));
                });
    }

    @Test
    void conflictViolationKeepsItsHttpStatus() {
        ReservationPolicyValidator validator = new ReservationPolicyValidator(List.of(
                ctx -> Optional.of(RuleViolation.conflict("SLOT_HELD_FOR_WAITLIST", "zarezerwowane dla kolejki"))));

        assertThatThrownBy(() -> validator.validate(context))
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus().value()).isEqualTo(409));
    }

    @Test
    void violationsCanBeQueriedWithoutThrowing() {
        ReservationPolicyValidator validator = new ReservationPolicyValidator(List.of(
                ctx -> Optional.of(RuleViolation.unprocessable("A", "a"))));

        assertThat(validator.violations(context)).extracting(RuleViolation::code).containsExactly("A");
    }
}
