package pl.rbs.reservations.reservation.series;

import net.fortuna.ical4j.model.Recur;
import net.fortuna.ical4j.transform.recurrence.Frequency;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.common.TimeRange;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Rozwija regułę RRULE (RFC 5545, biblioteka ical4j) w listę przedziałów.
 *
 * <p>Daty liczone są w strefie lokalnej ({@code Europe/Warsaw}), dzięki czemu spotkanie „w każdy
 * poniedziałek o 10:00” pozostaje o 10:00 także po zmianie czasu (HS-02). Do bazy trafia UTC.
 */
@Component
public class RecurrenceExpander {

    /** Seria nie może sięgać dalej niż rok od pierwszego wystąpienia. */
    static final Duration MAX_HORIZON = Duration.ofDays(366);
    static final Set<Frequency> ALLOWED_FREQUENCIES = EnumSet.of(Frequency.DAILY, Frequency.WEEKLY, Frequency.MONTHLY);

    public List<TimeRange> expand(String rrule, ZonedDateTime firstStart, Duration duration, int maxOccurrences) {
        Recur<ZonedDateTime> recur = parse(rrule);
        if (!ALLOWED_FREQUENCIES.contains(recur.getFrequency())) {
            throw invalid("Dozwolone częstotliwości: DAILY, WEEKLY, MONTHLY.");
        }
        if (recur.getCount() < 1 && recur.getUntil() == null) {
            throw invalid("Reguła musi określać koniec serii: COUNT albo UNTIL.");
        }
        ZonedDateTime horizon = firstStart.plus(MAX_HORIZON);
        List<ZonedDateTime> starts;
        try {
            starts = recur.getDates(firstStart, firstStart, horizon, maxOccurrences + 1);
        } catch (RuntimeException ex) {
            throw invalid("Nie udało się wyznaczyć terminów: " + ex.getMessage());
        }
        if (starts.size() > maxOccurrences) {
            throw ApiException.unprocessable(ErrorCodes.SERIES_TOO_LONG,
                    "Seria może mieć najwyżej " + maxOccurrences + " wystąpień w ciągu roku.");
        }
        if (starts.isEmpty()) {
            throw invalid("Reguła nie wyznacza żadnego terminu.");
        }
        return starts.stream()
                .sorted()
                .map(start -> new TimeRange(start.toInstant(), start.plus(duration).toInstant()))
                .toList();
    }

    @SuppressWarnings("unchecked")
    static Recur<ZonedDateTime> parse(String rrule) {
        if (rrule == null || rrule.isBlank()) {
            throw invalid("Reguła RRULE jest wymagana.");
        }
        String value = rrule.trim();
        if (value.toUpperCase(Locale.ROOT).startsWith("RRULE:")) {
            value = value.substring("RRULE:".length());
        }
        try {
            return new Recur<>(value);
        } catch (RuntimeException ex) {
            throw invalid("Niepoprawna reguła RRULE: " + ex.getMessage());
        }
    }

    private static ApiException invalid(String message) {
        return ApiException.unprocessable(ErrorCodes.INVALID_RRULE, message);
    }
}
