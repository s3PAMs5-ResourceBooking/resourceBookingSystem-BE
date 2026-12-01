package pl.rbs.reservations.calendar;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.testsupport.Fixtures;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class IcsCalendarWriterTest {

    private final IcsCalendarWriter writer = new IcsCalendarWriter();

    @Test
    void writesRfc5545CalendarWithUtcTimes() {
        Resource room = Fixtures.room("Sala A-244");
        room.setLocation("Budynek A");
        Reservation approved = reservation(room, "Wykład", "2026-12-07T10:00", "2026-12-07T12:00",
                ReservationStatus.APPROVED);
        Reservation pending = reservation(room, "Konsultacje", "2026-12-08T09:00", "2026-12-08T10:00",
                ReservationStatus.PENDING);

        String ics = writer.write("Rezerwacje — jan@test.local", List.of(approved, pending), Fixtures.NOW);

        assertThat(ics)
                .startsWith("BEGIN:VCALENDAR")
                .contains("VERSION:2.0")
                .contains("PRODID:" + IcsCalendarWriter.PROD_ID)
                .contains("X-WR-CALNAME:Rezerwacje — jan@test.local")
                .contains("UID:" + approved.getId() + "@reservations.local")
                .contains("DTSTART:20261207T090000Z")
                .contains("DTEND:20261207T110000Z")
                .contains("SUMMARY:Wykład")
                .contains("LOCATION:Sala A-244\\, Budynek A")
                .contains("STATUS:CONFIRMED")
                .contains("STATUS:TENTATIVE")
                .contains("\r\n");
        assertThat(ics.split("BEGIN:VEVENT", -1)).hasSize(3);
    }

    @Test
    void emptyCalendarIsStillValidDocument() {
        String ics = writer.write("Puste", List.of(), Fixtures.NOW);

        assertThat(ics).contains("BEGIN:VCALENDAR").contains("END:VCALENDAR").doesNotContain("VEVENT");
    }

    private static Reservation reservation(Resource room, String title, String start, String end,
                                           ReservationStatus status) {
        return Fixtures.withId(new Reservation(room, Fixtures.appUser(Fixtures.user()),
                new TimeRange(warsaw(start), warsaw(end)), title, status));
    }
}
