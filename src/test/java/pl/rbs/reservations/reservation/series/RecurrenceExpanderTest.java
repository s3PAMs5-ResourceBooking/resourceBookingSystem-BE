package pl.rbs.reservations.reservation.series;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.TimeRange;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.rbs.reservations.testsupport.Fixtures.WARSAW;

class RecurrenceExpanderTest {

    private final RecurrenceExpander expander = new RecurrenceExpander();
    /** Poniedziałek 2 marca 2026, 10:00 czasu polskiego (CET). */
    private final ZonedDateTime firstMonday = LocalDateTime.parse("2026-03-02T10:00").atZone(WARSAW);

    @Test
    void weeklySeriesWithCount() {
        List<TimeRange> occurrences = expander.expand("FREQ=WEEKLY;BYDAY=MO;COUNT=15", firstMonday,
                Duration.ofMinutes(90), 100);

        assertThat(occurrences).hasSize(15);
        assertThat(occurrences.getFirst().start()).isEqualTo(firstMonday.toInstant());
        assertThat(occurrences.getFirst().duration()).isEqualTo(Duration.ofMinutes(90));
        assertThat(occurrences.get(1).start()).isEqualTo(firstMonday.plusWeeks(1).toInstant());
    }

    @Test
    void localTimeIsKeptAcrossDaylightSavingChange() {
        // zmiana czasu w Polsce: 29.03.2026 — kolejne poniedziałki nadal o 10:00 lokalnie (HS-02)
        List<TimeRange> occurrences = expander.expand("FREQ=WEEKLY;COUNT=6", firstMonday, Duration.ofHours(1), 100);

        assertThat(occurrences).allSatisfy(range ->
                assertThat(range.start().atZone(WARSAW).toLocalTime()).isEqualTo(LocalTime.of(10, 0)));
        // w UTC godzina się przesuwa: 09:00Z zimą, 08:00Z latem
        assertThat(occurrences.getFirst().start().toString()).isEqualTo("2026-03-02T09:00:00Z");
        assertThat(occurrences.getLast().start().toString()).isEqualTo("2026-04-06T08:00:00Z");
    }

    @Test
    void untilBoundsTheSeries() {
        List<TimeRange> occurrences = expander.expand("FREQ=DAILY;UNTIL=20260306T235959Z", firstMonday,
                Duration.ofHours(1), 100);

        assertThat(occurrences).hasSize(5); // pon.–pt.
    }

    @Test
    void rrulePrefixIsAccepted() {
        assertThat(expander.expand("RRULE:FREQ=WEEKLY;COUNT=2", firstMonday, Duration.ofHours(1), 100)).hasSize(2);
    }

    @Test
    void seriesWithoutEndIsRejected() {
        assertThatThrownBy(() -> expander.expand("FREQ=WEEKLY;BYDAY=MO", firstMonday, Duration.ofHours(1), 100))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("INVALID_RRULE");
    }

    @Test
    void tooManyOccurrencesAreRejected() {
        assertThatThrownBy(() -> expander.expand("FREQ=DAILY;COUNT=200", firstMonday, Duration.ofHours(1), 100))
                .extracting("code").isEqualTo("SERIES_TOO_LONG");
    }

    @Test
    void sub_dailyFrequencyIsRejected() {
        assertThatThrownBy(() -> expander.expand("FREQ=MINUTELY;COUNT=5", firstMonday, Duration.ofMinutes(1), 100))
                .extracting("code").isEqualTo("INVALID_RRULE");
    }

    @Test
    void garbageIsRejected() {
        assertThatThrownBy(() -> expander.expand("to nie jest reguła", firstMonday, Duration.ofHours(1), 100))
                .extracting("code").isEqualTo("INVALID_RRULE");
        assertThatThrownBy(() -> expander.expand(" ", firstMonday, Duration.ofHours(1), 100))
                .extracting("code").isEqualTo("INVALID_RRULE");
    }
}
