package pl.rbs.reservations.common;

import java.time.Duration;
import java.time.Instant;

/**
 * Półotwarty przedział czasu [start, end) — ta sama semantyka co {@code tstzrange} w PostgreSQL.
 */
public record TimeRange(Instant start, Instant end) {

    public TimeRange {
        if (start == null || end == null) {
            throw ApiException.badRequest(ErrorCodes.INVALID_TIME_RANGE, "Początek i koniec przedziału są wymagane.");
        }
        if (!end.isAfter(start)) {
            throw ApiException.badRequest(ErrorCodes.INVALID_TIME_RANGE,
                    "Koniec przedziału musi być późniejszy niż początek.");
        }
    }

    public boolean overlaps(TimeRange other) {
        return start.isBefore(other.end) && other.start.isBefore(end);
    }

    public boolean contains(TimeRange other) {
        return !other.start.isBefore(start) && !other.end.isAfter(end);
    }

    public Duration duration() {
        return Duration.between(start, end);
    }
}
