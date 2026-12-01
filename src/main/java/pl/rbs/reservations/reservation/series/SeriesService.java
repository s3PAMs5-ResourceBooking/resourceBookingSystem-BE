package pl.rbs.reservations.reservation.series;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.rbs.reservations.audit.Audited;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.config.AppProperties;
import pl.rbs.reservations.reservation.application.ReservationPersister;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCancelled;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationSnapshot;
import pl.rbs.reservations.reservation.domain.ReservationEvents.SlotReleased;
import pl.rbs.reservations.reservation.domain.ReservationSeries;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.reservation.infrastructure.ReservationRepository;
import pl.rbs.reservations.reservation.infrastructure.ReservationSeriesRepository;
import pl.rbs.reservations.reservation.rules.ReservationContext;
import pl.rbs.reservations.reservation.rules.ReservationPolicyValidator;
import pl.rbs.reservations.reservation.rules.RuleViolation;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Rezerwacje cykliczne: podgląd konfliktów oraz zapis „wszystko albo nic” w jednej transakcji.
 */
@Service
@RequiredArgsConstructor
public class SeriesService {

    private final RecurrenceExpander expander;
    private final ReservationRepository reservationRepository;
    private final ReservationSeriesRepository seriesRepository;
    private final ResourceRepository resourceRepository;
    private final AppUserRepository userRepository;
    private final ReservationPolicyValidator policyValidator;
    private final ReservationPersister persister;
    private final ApplicationEventPublisher events;
    private final AppProperties properties;
    private final Clock clock;

    /**
     * Krok 1: lista wystąpień ze statusem AVAILABLE / CONFLICT / POLICY_VIOLATION — nic nie jest zapisywane.
     */
    @Transactional(readOnly = true)
    public List<SeriesOccurrence> preview(CurrentUser user, SeriesCommand command) {
        Resource resource = resource(command.resourceId(), false);
        return evaluate(user, resource, expand(command));
    }

    /**
     * Krok 2: atomowy zapis całej serii. Jeśli choć jedno wystąpienie koliduje (również w wyniku
     * wyścigu wykrytego przez więzy EXCLUDE), cała transakcja jest wycofywana.
     */
    @Audited(action = "RESERVATION_SERIES_CREATED", entityType = "RESERVATION_SERIES")
    @Transactional
    public SeriesResult create(CurrentUser user, SeriesCommand command) {
        Resource resource = resource(command.resourceId(), true);
        List<TimeRange> ranges = expand(command);
        List<SeriesOccurrence> occurrences = evaluate(user, resource, ranges);
        List<SeriesOccurrence> problems = occurrences.stream()
                .filter(o -> o.status() != SeriesOccurrence.Status.AVAILABLE)
                .toList();
        if (!problems.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.SERIES_CONFLICT, "Seria koliduje",
                    problems.size() + " z " + occurrences.size() + " terminów jest niedostępnych. "
                            + "Żadna rezerwacja z serii nie została utworzona.",
                    Map.of("occurrences", problems));
        }
        AppUser owner = userRepository.getReferenceById(user.id());
        ReservationSeries series = seriesRepository.save(new ReservationSeries(owner, resource,
                command.rrule().trim(), ranges.getFirst().start(), command.durationMin(),
                properties.timeZone().getId(), command.title()));
        ReservationStatus status = resource.isRequiresApproval() && !user.isAdmin()
                ? ReservationStatus.PENDING : ReservationStatus.APPROVED;
        List<Reservation> created = new ArrayList<>();
        for (TimeRange range : ranges) {
            Reservation reservation = new Reservation(resource, owner, range, command.title(), status);
            reservation.attachToSeries(series);
            created.add(persister.saveAndCheck(reservation));
        }
        events.publishEvent(new SeriesCreated(series.getId(), user.id(), resource.getName(), created.size(), status));
        return new SeriesResult(series, created);
    }

    @Transactional(readOnly = true)
    public SeriesResult get(CurrentUser user, UUID seriesId) {
        ReservationSeries series = series(user, seriesId);
        return new SeriesResult(series, reservationRepository.findBySeriesIdOrderByStartAt(seriesId));
    }

    /**
     * Anuluje przyszłe, aktywne wystąpienia serii. Wystąpienia zakończone pozostają w historii.
     */
    @Audited(action = "RESERVATION_SERIES_CANCELLED", entityType = "RESERVATION_SERIES")
    @Transactional
    public SeriesResult cancel(CurrentUser user, UUID seriesId) {
        ReservationSeries series = series(user, seriesId);
        Instant now = clock.instant();
        List<Reservation> future = reservationRepository.findBySeriesIdAndStatusInAndEndAtAfter(seriesId,
                ReservationStatus.ACTIVE, now);
        boolean byAdmin = !series.getUser().getId().equals(user.id());
        for (Reservation reservation : future) {
            reservation.cancel(user.id(), now);
            events.publishEvent(new ReservationCancelled(ReservationSnapshot.of(reservation), user.id(), byAdmin, null));
            events.publishEvent(new SlotReleased(reservation.getResource().getId(), reservation.range()));
        }
        series.markCancelled(now);
        return new SeriesResult(series, reservationRepository.findBySeriesIdOrderByStartAt(seriesId));
    }

    List<SeriesOccurrence> evaluate(CurrentUser user, Resource resource, List<TimeRange> ranges) {
        Instant now = clock.instant();
        TimeRange whole = new TimeRange(ranges.getFirst().start(), ranges.getLast().end());
        List<TimeRange> taken = reservationRepository.findOverlapping(resource.getId(), whole.start(), whole.end(),
                ReservationStatus.ACTIVE).stream().map(Reservation::range).toList();
        List<SeriesOccurrence> result = new ArrayList<>();
        for (int i = 0; i < ranges.size(); i++) {
            TimeRange range = ranges.get(i);
            List<String> violations = policyValidator.violations(new ReservationContext(resource, user, range, now,
                    properties.timeZone())).stream().map(RuleViolation::code).toList();
            SeriesOccurrence.Status status;
            if (!violations.isEmpty()) {
                status = SeriesOccurrence.Status.POLICY_VIOLATION;
            } else if (taken.stream().anyMatch(range::overlaps)) {
                status = SeriesOccurrence.Status.CONFLICT;
            } else {
                status = SeriesOccurrence.Status.AVAILABLE;
            }
            result.add(new SeriesOccurrence(i + 1, range.start(), range.end(), status, violations));
        }
        return result;
    }

    private List<TimeRange> expand(SeriesCommand command) {
        if (command.durationMin() <= 0) {
            throw ApiException.badRequest(ErrorCodes.INVALID_TIME_RANGE, "Czas trwania musi być dodatni.");
        }
        return expander.expand(command.rrule(), command.firstStartAt().atZoneSameInstant(properties.timeZone()),
                Duration.ofMinutes(command.durationMin()), properties.reservation().maxSeriesOccurrences());
    }

    private Resource resource(UUID id, boolean lock) {
        return (lock ? resourceRepository.findForReservation(id) : resourceRepository.findById(id))
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.RESOURCE_NOT_FOUND, "Nie znaleziono zasobu " + id + "."));
    }

    private ReservationSeries series(CurrentUser user, UUID seriesId) {
        ReservationSeries series = seriesRepository.findById(seriesId).orElseThrow(() -> ApiException.notFound(
                ErrorCodes.SERIES_NOT_FOUND, "Nie znaleziono serii " + seriesId + "."));
        if (!user.isAdmin() && !series.getUser().getId().equals(user.id())) {
            throw ApiException.notFound(ErrorCodes.SERIES_NOT_FOUND, "Nie znaleziono serii " + seriesId + ".");
        }
        return series;
    }

    public record SeriesCommand(UUID resourceId, OffsetDateTime firstStartAt, int durationMin, String rrule,
                                String title) {
    }

    public record SeriesOccurrence(int index, Instant startAt, Instant endAt, Status status, List<String> violations) {
        public enum Status { AVAILABLE, CONFLICT, POLICY_VIOLATION }
    }

    public record SeriesResult(ReservationSeries series, List<Reservation> reservations) {
        public UUID id() {
            return series.getId();
        }
    }

    public record SeriesCreated(UUID seriesId, UUID userId, String resourceName, int occurrences,
                                ReservationStatus status) {
    }
}
