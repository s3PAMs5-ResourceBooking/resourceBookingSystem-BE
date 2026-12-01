package pl.rbs.reservations.notification.application;

import org.springframework.stereotype.Component;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.config.AppProperties;
import pl.rbs.reservations.notification.application.NotificationService.NotificationMessage;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCancelled;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCreated;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationDecided;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationNoShow;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationRescheduled;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationSnapshot;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.reservation.series.SeriesService.SeriesCreated;
import pl.rbs.reservations.waitlist.application.WaitlistEvents.EntryCancelled;
import pl.rbs.reservations.waitlist.application.WaitlistEvents.SlotOffered;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

/**
 * Treść powiadomień dla zdarzeń domenowych (czas w strefie lokalnej, po polsku).
 */
@Component
public class NotificationMessages {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm",
            Locale.forLanguageTag("pl"));
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    static final String ADMIN_PENDING_LINK = "/admin/reservations?status=PENDING";

    private final ZoneId zone;

    public NotificationMessages(AppProperties properties) {
        this.zone = properties.timeZone();
    }

    /** Potwierdzenie złożenia wniosku — tylko dla rezerwacji wymagających akceptacji. */
    public Optional<NotificationMessage> created(ReservationCreated event) {
        ReservationSnapshot r = event.reservation();
        if (r.status() != ReservationStatus.PENDING) {
            return Optional.empty();
        }
        return Optional.of(new NotificationMessage("RESERVATION_PENDING", "Wniosek oczekuje na akceptację",
                describe(r) + " czeka na decyzję administratora.", link(r)));
    }

    public NotificationMessage decided(ReservationDecided event) {
        ReservationSnapshot r = event.reservation();
        if (event.approved()) {
            return new NotificationMessage("RESERVATION_APPROVED", "Rezerwacja zatwierdzona",
                    describe(r) + " została zatwierdzona.", link(r));
        }
        String who = event.decidedBy() == null ? "automatycznie" : "przez administratora";
        return new NotificationMessage("RESERVATION_REJECTED", "Wniosek odrzucony",
                describe(r) + " została odrzucona " + who + ".\nUzasadnienie: " + event.reason(), link(r));
    }

    /** Informacja o anulowaniu — tylko gdy zrobił to administrator, nie sam właściciel. */
    public Optional<NotificationMessage> cancelled(ReservationCancelled event) {
        if (!event.byAdmin()) {
            return Optional.empty();
        }
        ReservationSnapshot r = event.reservation();
        String reason = event.reason() == null ? "" : "\nPowód: " + event.reason();
        return Optional.of(new NotificationMessage("RESERVATION_CANCELLED_BY_ADMIN", "Rezerwacja anulowana",
                describe(r) + " została anulowana przez administratora." + reason, link(r)));
    }

    public NotificationMessage noShow(ReservationNoShow event) {
        ReservationSnapshot r = event.reservation();
        return new NotificationMessage("RESERVATION_NO_SHOW", "Nie potwierdzono obecności",
                describe(r) + " nie została potwierdzona (check-in) w wymaganym czasie, więc termin został "
                        + "zwolniony dla innych.", link(r));
    }

    public NotificationMessage waitlistCancelled(EntryCancelled event) {
        return new NotificationMessage("WAITLIST_CANCELLED", "Anulowano oczekiwanie na termin",
                "Twój wpis na liście oczekujących na zasób „" + event.resourceName() + "” (" + format(event.range())
                        + ") został anulowany.\nPowód: " + event.reason(), "/waitlist");
    }

    public Optional<NotificationMessage> rescheduled(ReservationRescheduled event) {
        ReservationSnapshot r = event.reservation();
        if (r.status() != ReservationStatus.PENDING) {
            return Optional.empty();
        }
        return Optional.of(new NotificationMessage("RESERVATION_PENDING", "Zmieniony termin czeka na akceptację",
                describe(r) + " po zmianie terminu ponownie czeka na decyzję administratora.", link(r)));
    }

    public NotificationMessage seriesCreated(SeriesCreated event) {
        String state = event.status() == ReservationStatus.PENDING ? "czeka na akceptację" : "została potwierdzona";
        return new NotificationMessage("SERIES_CREATED", "Utworzono serię rezerwacji",
                "Seria " + event.occurrences() + " rezerwacji zasobu „" + event.resourceName() + "” " + state + ".",
                "/reservations/series/" + event.seriesId());
    }

    public NotificationMessage slotOffered(SlotOffered event) {
        return new NotificationMessage("WAITLIST_SLOT_AVAILABLE", "Zwolnił się termin z listy oczekujących",
                "Termin zasobu „" + event.resourceName() + "” " + format(event.range()) + " jest wolny.\n"
                        + "Masz pierwszeństwo rezerwacji do " + format(event.holdUntil()) + ".",
                "/resources/" + event.resourceId());
    }

    /** Dla administratorów: nowy wniosek (albo zmieniony termin) czeka na decyzję. */
    public NotificationMessage approvalRequested(ReservationSnapshot r, String requester, boolean rescheduled) {
        String what = rescheduled ? "Zmieniony termin rezerwacji" : "Nowy wniosek";
        return new NotificationMessage("APPROVAL_REQUESTED", what + " do akceptacji",
                requester + " — " + describe(r) + " czeka na Twoją decyzję.", ADMIN_PENDING_LINK);
    }

    /** Dla administratorów: cała seria czeka na decyzję (jedno powiadomienie zamiast N). */
    public NotificationMessage seriesApprovalRequested(SeriesCreated event, String requester) {
        return new NotificationMessage("APPROVAL_REQUESTED", "Nowa seria do akceptacji",
                requester + " złożył(a) serię " + event.occurrences() + " rezerwacji zasobu „" + event.resourceName()
                        + "”. Wnioski czekają na Twoją decyzję.", ADMIN_PENDING_LINK);
    }

    String format(TimeRange range) {
        ZonedDateTime start = range.start().atZone(zone);
        ZonedDateTime end = range.end().atZone(zone);
        String endText = start.toLocalDate().equals(end.toLocalDate()) ? TIME.format(end) : DATE_TIME.format(end);
        return DATE_TIME.format(start) + " – " + endText;
    }

    String format(Instant instant) {
        return DATE_TIME.format(instant.atZone(zone));
    }

    private String describe(ReservationSnapshot r) {
        return "Rezerwacja „" + r.title() + "” (" + r.resourceName() + ", " + format(r.range()) + ")";
    }

    private static String link(ReservationSnapshot r) {
        return "/reservations/" + r.reservationId();
    }
}
