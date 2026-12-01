package pl.rbs.reservations.resource.domain;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.time.DayOfWeek;
import java.time.LocalTime;

/**
 * Okno godzinowe, w którym zasób może być rezerwowany (czas lokalny strefy aplikacji).
 *
 * @param dayOfWeek 1 = poniedziałek … 7 = niedziela (ISO-8601)
 */
@Embeddable
public record AvailabilityWindow(
        @Column(name = "day_of_week", nullable = false) @JdbcTypeCode(SqlTypes.SMALLINT) int dayOfWeek,
        @Column(name = "start_time", nullable = false) LocalTime startTime,
        @Column(name = "end_time", nullable = false) LocalTime endTime) {

    public DayOfWeek day() {
        return DayOfWeek.of(dayOfWeek);
    }

    public boolean covers(DayOfWeek day, LocalTime from, LocalTime to) {
        return day() == day && !from.isBefore(startTime) && !to.isAfter(endTime);
    }

    public boolean overlaps(AvailabilityWindow other) {
        return dayOfWeek == other.dayOfWeek
                && startTime.isBefore(other.endTime) && other.startTime.isBefore(endTime);
    }
}
