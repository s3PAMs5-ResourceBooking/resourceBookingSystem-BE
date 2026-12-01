package pl.rbs.reservations.calendar;

import net.fortuna.ical4j.data.CalendarOutputter;
import net.fortuna.ical4j.model.Calendar;
import net.fortuna.ical4j.model.component.VEvent;
import net.fortuna.ical4j.model.property.Description;
import net.fortuna.ical4j.model.property.DtStamp;
import net.fortuna.ical4j.model.property.Location;
import net.fortuna.ical4j.model.property.Sequence;
import net.fortuna.ical4j.model.property.Status;
import net.fortuna.ical4j.model.property.Uid;
import net.fortuna.ical4j.model.property.XProperty;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.domain.ReservationStatus;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.List;

/**
 * Generuje kalendarz iCalendar (RFC 5545) z rezerwacjami użytkownika — biblioteka ical4j.
 * Czasy w UTC ({@code DTSTART:20261207T090000Z}), klient kalendarza pokaże je w swojej strefie.
 */
@Component
public class IcsCalendarWriter {

    static final String PROD_ID = "-//Resource Booking System//Rezerwacje//PL";
    static final String UID_DOMAIN = "@reservations.local";

    public String write(String calendarName, List<Reservation> reservations, Instant generatedAt) {
        Calendar calendar = new Calendar()
                .withProdId(PROD_ID)
                .withDefaults()
                .withProperty(new XProperty("X-WR-CALNAME", calendarName))
                .getFluentTarget();
        for (Reservation reservation : reservations) {
            calendar.add(toEvent(reservation, generatedAt));
        }
        StringWriter out = new StringWriter();
        try {
            new CalendarOutputter(false).output(calendar, out);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return out.toString();
    }

    VEvent toEvent(Reservation reservation, Instant generatedAt) {
        VEvent event = new VEvent(reservation.getStartAt(), reservation.getEndAt(), reservation.getTitle());
        event.add(new Uid(reservation.getId() + UID_DOMAIN));
        event.add(new DtStamp(generatedAt));
        event.add(new Sequence(reservation.getVersion()));
        event.add(new Status(reservation.getStatus() == ReservationStatus.APPROVED ? "CONFIRMED" : "TENTATIVE"));
        String location = reservation.getResource().getName()
                + (reservation.getResource().getLocation() == null ? "" : ", " + reservation.getResource().getLocation());
        event.add(new Location(location));
        event.add(new Description("Zasób: " + reservation.getResource().getName() + "\nStatus: "
                + (reservation.getStatus() == ReservationStatus.APPROVED ? "potwierdzona" : "oczekuje na akceptację")));
        return event;
    }
}
