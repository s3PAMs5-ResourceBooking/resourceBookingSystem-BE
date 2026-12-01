package pl.rbs.reservations.reservation.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.rbs.reservations.audit.AuditService;
import pl.rbs.reservations.audit.Audited;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.config.AppProperties;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCancelled;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCreated;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationDecided;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationNoShow;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationRescheduled;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationSnapshot;
import pl.rbs.reservations.reservation.domain.ReservationEvents.SlotReleased;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.reservation.infrastructure.ReservationRepository;
import pl.rbs.reservations.reservation.rules.ReservationContext;
import pl.rbs.reservations.reservation.rules.ReservationPolicyValidator;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.domain.ResourceDeactivated;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cykl życia rezerwacji: utworzenie, zmiana terminu, anulowanie, decyzja administratora.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReservationService {

    static final Duration MAX_QUERY_RANGE = Duration.ofDays(400);
    static final String ENTITY = "RESERVATION";
    static final String AUTO_REJECT_REASON = "Wniosek nie został rozpatrzony przed terminem rozpoczęcia.";

    private final ReservationRepository repository;
    private final ResourceRepository resourceRepository;
    private final AppUserRepository userRepository;
    private final ReservationPolicyValidator policyValidator;
    private final ReservationPersister persister;
    private final ApplicationEventPublisher events;
    private final AppProperties properties;
    private final Clock clock;
    private final AuditService auditService;

    @Audited(action = "RESERVATION_CREATED", entityType = "RESERVATION")
    @Transactional
    public Reservation create(CurrentUser user, CreateReservationCommand command) {
        Resource resource = resourceRepository.findForReservation(command.resourceId())
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.RESOURCE_NOT_FOUND,
                        "Nie znaleziono zasobu " + command.resourceId() + "."));
        TimeRange range = new TimeRange(command.startAt(), command.endAt());
        policyValidator.validate(new ReservationContext(resource, user, range, clock.instant(),
                properties.timeZone()));
        if (repository.existsOverlapping(resource.getId(), range.start(), range.end())) {
            throw ReservationPersister.conflict();
        }
        ReservationStatus status = resource.isRequiresApproval() && !user.isAdmin()
                ? ReservationStatus.PENDING
                : ReservationStatus.APPROVED;
        Reservation reservation = persister.saveAndCheck(new Reservation(resource,
                userRepository.getReferenceById(user.id()), range, command.title(), status));
        events.publishEvent(new ReservationCreated(ReservationSnapshot.of(reservation)));
        return reservation;
    }

    @Audited(action = "RESERVATION_RESCHEDULED", entityType = "RESERVATION")
    @Transactional
    public Reservation reschedule(CurrentUser user, UUID id, RescheduleCommand command) {
        Reservation reservation = getForModification(user, id);
        if (command.expectedVersion() != null && command.expectedVersion() != reservation.getVersion()) {
            throw ApiException.conflict(ErrorCodes.CONCURRENT_MODIFICATION,
                    "Rezerwacja została w międzyczasie zmieniona. Odśwież dane i spróbuj ponownie.");
        }
        TimeRange previous = reservation.range();
        TimeRange range = new TimeRange(command.startAt(), command.endAt());
        Instant now = clock.instant();
        if (!range.equals(previous)) {
            policyValidator.validate(new ReservationContext(reservation.getResource(), user, range, now,
                    properties.timeZone()));
            if (repository.existsOverlappingExcept(reservation.getResource().getId(), range.start(), range.end(),
                    reservation.getId())) {
                throw ReservationPersister.conflict();
            }
        }
        reservation.reschedule(range, command.title(),
                reservation.getResource().isRequiresApproval() && !user.isAdmin(), now);
        persister.saveAndCheck(reservation);
        if (!range.equals(previous)) {
            events.publishEvent(new ReservationRescheduled(ReservationSnapshot.of(reservation), previous));
            events.publishEvent(new SlotReleased(reservation.getResource().getId(), previous));
        }
        return reservation;
    }

    @Audited(action = "RESERVATION_CANCELLED", entityType = "RESERVATION")
    @Transactional
    public Reservation cancel(CurrentUser user, UUID id) {
        Reservation reservation = getForModification(user, id);
        reservation.cancel(user.id(), clock.instant());
        boolean byAdmin = !reservation.isOwnedBy(user.id());
        events.publishEvent(new ReservationCancelled(ReservationSnapshot.of(reservation), user.id(), byAdmin, null));
        events.publishEvent(new SlotReleased(reservation.getResource().getId(), reservation.range()));
        return reservation;
    }

    @Audited(action = "RESERVATION_APPROVED", entityType = "RESERVATION")
    @Transactional
    public Reservation approve(CurrentUser admin, UUID id) {
        Reservation reservation = find(id);
        if (!reservation.getEndAt().isAfter(clock.instant())) {
            throw ApiException.unprocessable(ErrorCodes.RESERVATION_ALREADY_FINISHED,
                    "Nie można zatwierdzić wniosku na termin, który już minął.");
        }
        reservation.approve(admin.id(), clock.instant());
        events.publishEvent(new ReservationDecided(ReservationSnapshot.of(reservation), true, null, admin.id()));
        return reservation;
    }

    @Audited(action = "RESERVATION_REJECTED", entityType = "RESERVATION")
    @Transactional
    public Reservation reject(CurrentUser admin, UUID id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw ApiException.badRequest(ErrorCodes.REJECT_REASON_REQUIRED, "Podaj uzasadnienie odrzucenia wniosku.");
        }
        Reservation reservation = find(id);
        reservation.reject(admin.id(), reason.trim(), clock.instant());
        events.publishEvent(new ReservationDecided(ReservationSnapshot.of(reservation), false, reason.trim(),
                admin.id()));
        events.publishEvent(new SlotReleased(reservation.getResource().getId(), reservation.range()));
        return reservation;
    }

    /**
     * HS-03: wniosek PENDING, którego termin już się rozpoczął, jest automatycznie odrzucany.
     */
    @Transactional
    public int rejectExpiredPending() {
        Instant now = clock.instant();
        List<Reservation> expired = repository.findByStatusAndStartAtLessThanEqual(ReservationStatus.PENDING, now);
        for (Reservation reservation : expired) {
            reservation.reject(null, AUTO_REJECT_REASON, now);
            auditService.record(null, "RESERVATION_AUTO_REJECTED", ENTITY, reservation.getId(),
                    Map.of("reason", AUTO_REJECT_REASON));
            events.publishEvent(new ReservationDecided(ReservationSnapshot.of(reservation), false,
                    AUTO_REJECT_REASON, null));
        }
        if (!expired.isEmpty()) {
            log.info("Automatycznie odrzucono {} nierozpatrzonych wniosków", expired.size());
        }
        return expired.size();
    }

    /**
     * Potwierdzenie obecności przez właściciela (lub administratora w jego imieniu).
     */
    @Audited(action = "RESERVATION_CHECKED_IN", entityType = ENTITY)
    @Transactional
    public Reservation checkIn(CurrentUser user, UUID id) {
        Reservation reservation = getForModification(user, id);
        reservation.checkIn(clock.instant(), properties.reservation().checkInOpens(),
                properties.reservation().checkInGrace());
        return reservation;
    }

    /**
     * „Rezerwacje widmo”: brak potwierdzenia obecności w oknie tolerancji → NO_SHOW. Pozostały czas
     * terminu wraca do puli (zdarzenie {@link SlotReleased} uruchamia listę oczekujących).
     */
    @Transactional
    public int markNoShows() {
        Instant now = clock.instant();
        List<Reservation> missed = repository.findMissedCheckIns(
                now.minus(properties.reservation().checkInGrace()), now);
        for (Reservation reservation : missed) {
            reservation.markNoShow();
            auditService.record(null, "RESERVATION_NO_SHOW", ENTITY, reservation.getId(),
                    Map.of("resourceId", reservation.getResource().getId().toString()));
            events.publishEvent(new ReservationNoShow(ReservationSnapshot.of(reservation)));
            if (reservation.getEndAt().isAfter(now)) {
                events.publishEvent(new SlotReleased(reservation.getResource().getId(),
                        new TimeRange(now, reservation.getEndAt())));
            }
        }
        if (!missed.isEmpty()) {
            log.info("Oznaczono {} rezerwacji jako NO_SHOW", missed.size());
        }
        return missed.size();
    }

    /**
     * Zasób wycofany przez administratora: przyszłe aktywne rezerwacje są anulowane w tej samej
     * transakcji, a właściciele dostają powiadomienie z powodem. Trwające rezerwacje zostają.
     */
    @Transactional
    public int cancelForDeactivatedResource(ResourceDeactivated event) {
        Instant now = clock.instant();
        List<Reservation> upcoming = repository.findByResourceIdAndStatusInAndStartAtAfter(event.resourceId(),
                ReservationStatus.ACTIVE, now);
        for (Reservation reservation : upcoming) {
            reservation.cancel(event.adminId(), now);
            auditService.record(event.adminId(), "RESERVATION_CANCELLED_RESOURCE_DEACTIVATED", ENTITY,
                    reservation.getId(), Map.of("resourceId", event.resourceId().toString()));
            events.publishEvent(new ReservationCancelled(ReservationSnapshot.of(reservation), event.adminId(),
                    true, event.reason()));
        }
        if (!upcoming.isEmpty()) {
            log.info("Wycofanie zasobu {}: anulowano {} przyszłych rezerwacji", event.resourceId(), upcoming.size());
        }
        return upcoming.size();
    }

    @Transactional(readOnly = true)
    public Reservation get(CurrentUser user, UUID id) {
        Reservation reservation = find(id);
        if (!user.isAdmin() && !reservation.isOwnedBy(user.id())) {
            // nie zdradzamy istnienia cudzych rezerwacji
            throw notFound(id);
        }
        return reservation;
    }

    @Transactional(readOnly = true)
    public List<Reservation> listForUser(UUID userId, TimeRange range, Collection<ReservationStatus> statuses) {
        checkQueryRange(range);
        return repository.findForUser(userId, range.start(), range.end(), statuses);
    }

    /**
     * Zanonimizowane obłożenie zasobu (bez danych rezerwujących) do widoku kalendarza.
     */
    @Transactional(readOnly = true)
    public List<Reservation> occupancy(UUID resourceId, TimeRange range) {
        checkQueryRange(range);
        if (!resourceRepository.existsById(resourceId)) {
            throw ApiException.notFound(ErrorCodes.RESOURCE_NOT_FOUND, "Nie znaleziono zasobu " + resourceId + ".");
        }
        return repository.findOverlapping(resourceId, range.start(), range.end(), ReservationStatus.ACTIVE);
    }

    @Transactional(readOnly = true)
    public Page<Reservation> search(AdminReservationQuery query, int page, int size) {
        return repository.findAll(toSpecification(query),
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "startAt")));
    }

    static Specification<Reservation> toSpecification(AdminReservationQuery query) {
        Specification<Reservation> spec = (root, cq, cb) -> cb.conjunction();
        if (query.status() != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("status"), query.status()));
        }
        if (query.resourceId() != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("resource").get("id"), query.resourceId()));
        }
        if (query.userId() != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("user").get("id"), query.userId()));
        }
        if (query.from() != null) {
            spec = spec.and((root, cq, cb) -> cb.greaterThan(root.get("endAt"), query.from()));
        }
        if (query.to() != null) {
            spec = spec.and((root, cq, cb) -> cb.lessThan(root.get("startAt"), query.to()));
        }
        return spec;
    }

    private Reservation getForModification(CurrentUser user, UUID id) {
        Reservation reservation = find(id);
        if (!user.isAdmin() && !reservation.isOwnedBy(user.id())) {
            throw ApiException.forbidden(ErrorCodes.NOT_RESERVATION_OWNER,
                    "Możesz zmieniać wyłącznie własne rezerwacje.");
        }
        return reservation;
    }

    private Reservation find(UUID id) {
        return repository.findById(id).orElseThrow(() -> notFound(id));
    }

    private static ApiException notFound(UUID id) {
        return ApiException.notFound(ErrorCodes.RESERVATION_NOT_FOUND, "Nie znaleziono rezerwacji " + id + ".");
    }

    private static void checkQueryRange(TimeRange range) {
        if (range.duration().compareTo(MAX_QUERY_RANGE) > 0) {
            throw ApiException.badRequest(ErrorCodes.INVALID_TIME_RANGE,
                    "Zakres zapytania nie może przekraczać " + MAX_QUERY_RANGE.toDays() + " dni.");
        }
    }

    public record CreateReservationCommand(UUID resourceId, Instant startAt, Instant endAt, String title) {
    }

    public record RescheduleCommand(Instant startAt, Instant endAt, String title, Integer expectedVersion) {
    }

    public record AdminReservationQuery(ReservationStatus status, UUID resourceId, UUID userId, Instant from,
                                        Instant to) {
    }
}
