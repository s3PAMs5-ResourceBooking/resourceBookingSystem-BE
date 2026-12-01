package pl.rbs.reservations.waitlist.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.rbs.reservations.audit.AuditService;
import pl.rbs.reservations.audit.Audited;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.config.AppProperties;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationSnapshot;
import pl.rbs.reservations.reservation.infrastructure.ReservationRepository;
import pl.rbs.reservations.reservation.rules.ReservationContext;
import pl.rbs.reservations.reservation.rules.ReservationPolicyValidator;
import pl.rbs.reservations.reservation.rules.RuleViolation;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.domain.ResourceDeactivated;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;
import pl.rbs.reservations.waitlist.domain.WaitlistEntry;
import pl.rbs.reservations.waitlist.domain.WaitlistStatus;
import pl.rbs.reservations.waitlist.infrastructure.WaitlistRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Lista oczekujących (F12, ADR-006).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WaitlistService {

    /** Ile osób można powiadomić po jednym zwolnieniu (różne, nienakładające się terminy). */
    static final int MAX_OFFERS_PER_RELEASE = 20;
    static final String ENTITY = "WAITLIST_ENTRY";

    private final WaitlistRepository repository;
    private final ReservationRepository reservationRepository;
    private final ResourceRepository resourceRepository;
    private final AppUserRepository userRepository;
    private final ReservationPolicyValidator policyValidator;
    private final ApplicationEventPublisher events;
    private final AppProperties properties;
    private final Clock clock;
    private final AuditService auditService;

    @Audited(action = "WAITLIST_JOINED", entityType = "WAITLIST_ENTRY")
    @Transactional
    public WaitlistEntry join(CurrentUser user, UUID resourceId, TimeRange range) {
        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.RESOURCE_NOT_FOUND,
                        "Nie znaleziono zasobu " + resourceId + "."));
        Instant now = clock.instant();
        // te same reguły co przy rezerwacji — poza blokadą przez cudze okno wyłączności (wtedy właśnie warto czekać)
        List<RuleViolation> violations = policyValidator.violations(
                        new ReservationContext(resource, user, range, now, properties.timeZone())).stream()
                .filter(v -> !ErrorCodes.SLOT_HELD_FOR_WAITLIST.equals(v.code()))
                .toList();
        if (!violations.isEmpty()) {
            RuleViolation first = violations.getFirst();
            throw new ApiException(first.status(), first.code(), "Termin narusza reguły zasobu", first.message());
        }
        boolean occupied = reservationRepository.existsOverlapping(resourceId, range.start(), range.end())
                || repository.existsHeldByOthers(resourceId, range.start(), range.end(), now, user.id());
        if (!occupied) {
            throw ApiException.conflict(ErrorCodes.SLOT_AVAILABLE,
                    "Termin jest wolny — możesz go zarezerwować bezpośrednio.");
        }
        if (repository.existsActiveDuplicate(user.id(), resourceId, range.start(), range.end())) {
            throw ApiException.conflict(ErrorCodes.ALREADY_ON_WAITLIST, "Jesteś już na liście oczekujących na ten termin.");
        }
        return repository.save(new WaitlistEntry(resource, userRepository.getReferenceById(user.id()), range));
    }

    @Audited(action = "WAITLIST_LEFT", entityType = "WAITLIST_ENTRY")
    @Transactional
    public WaitlistEntry leave(CurrentUser user, UUID entryId) {
        WaitlistEntry entry = repository.findById(entryId)
                .filter(e -> user.isAdmin() || e.isOwnedBy(user.id()))
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.WAITLIST_ENTRY_NOT_FOUND,
                        "Nie znaleziono wpisu listy oczekujących " + entryId + "."));
        boolean wasHolding = entry.isHolding(clock.instant());
        entry.cancel();
        if (wasHolding) {
            // rezygnacja w trakcie okna wyłączności — termin przechodzi na kolejną osobę
            events.publishEvent(new WaitlistHoldReleased(entry.getResource().getId(), entry.range()));
        }
        return entry;
    }

    @Transactional(readOnly = true)
    public Page<WaitlistEntry> mine(UUID userId, int page, int size) {
        return repository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size));
    }

    @Transactional(readOnly = true)
    public Page<WaitlistEntry> forResource(UUID resourceId, int page, int size) {
        return repository.findByResourceIdAndStatusInOrderByCreatedAtAsc(resourceId, WaitlistStatus.ACTIVE,
                PageRequest.of(page, size));
    }

    /** Pozycja w kolejce (1 = następny), {@code null} dla wpisów nieoczekujących. */
    @Transactional(readOnly = true)
    public Long position(WaitlistEntry entry) {
        if (entry.getStatus() != WaitlistStatus.WAITING || entry.getCreatedAt() == null) {
            return null;
        }
        return repository.countAhead(entry.getResource().getId(), entry.getStartAt(), entry.getEndAt(),
                entry.getCreatedAt()) + 1;
    }

    /**
     * Po zwolnieniu terminu: kolejni oczekujący (FIFO) dostają okno wyłączności. Własna transakcja,
     * bo wywoływane po zatwierdzeniu transakcji, która termin zwolniła.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int processRelease(UUID resourceId, TimeRange released) {
        Instant now = clock.instant();
        Duration exclusivity = Duration.ofMinutes(properties.waitlist().exclusivityMinutes());
        int offered = 0;
        while (offered < MAX_OFFERS_PER_RELEASE) {
            Optional<WaitlistEntry> candidate = repository.lockNextCandidate(resourceId, released.start(),
                    released.end(), now);
            if (candidate.isEmpty()) {
                break;
            }
            WaitlistEntry entry = candidate.get();
            entry.offer(now, exclusivity);
            repository.saveAndFlush(entry); // kolejne zapytanie musi już widzieć to okno wyłączności
            auditService.record(null, "WAITLIST_SLOT_OFFERED", ENTITY, entry.getId(),
                    Map.of("holdUntil", entry.getExpiresAt().toString()));
            events.publishEvent(new WaitlistEvents.SlotOffered(entry.getId(), entry.getUser().getId(), resourceId,
                    entry.getResource().getName(), entry.range(), entry.getExpiresAt()));
            offered++;
        }
        if (offered > 0) {
            log.info("Zwolniony termin zasobu {}: powiadomiono {} oczekujących", resourceId, offered);
        }
        return offered;
    }

    /**
     * Wygasza okna wyłączności po czasie (termin przechodzi dalej) oraz wpisy na terminy, które już się zaczęły.
     */
    @Transactional
    public List<WaitlistHoldReleased> expireHolds() {
        Instant now = clock.instant();
        List<WaitlistHoldReleased> released = new ArrayList<>();
        for (WaitlistEntry entry : repository.findByStatusAndExpiresAtLessThanEqual(WaitlistStatus.NOTIFIED, now)) {
            entry.expire();
            auditService.record(null, "WAITLIST_HOLD_EXPIRED", ENTITY, entry.getId(), Map.of());
            released.add(new WaitlistHoldReleased(entry.getResource().getId(), entry.range()));
        }
        repository.findByStatusAndStartAtLessThanEqual(WaitlistStatus.WAITING, now).forEach(WaitlistEntry::expire);
        return released;
    }

    /**
     * Zasób wycofany z rezerwacji: aktywne wpisy tracą sens — anulujemy je i informujemy oczekujących.
     */
    @Transactional
    public int cancelForDeactivatedResource(ResourceDeactivated event) {
        List<WaitlistEntry> active = repository.findByResourceIdAndStatusIn(event.resourceId(), WaitlistStatus.ACTIVE);
        for (WaitlistEntry entry : active) {
            entry.cancel();
            auditService.record(event.adminId(), "WAITLIST_CANCELLED_RESOURCE_DEACTIVATED", ENTITY, entry.getId(),
                    Map.of("resourceId", event.resourceId().toString()));
            events.publishEvent(new WaitlistEvents.EntryCancelled(entry.getId(), entry.getUser().getId(),
                    event.resourceName(), entry.range(), event.reason()));
        }
        return active.size();
    }

    /**
     * Rezerwacja złożona przez oczekującego realizuje jego wpis (w tej samej transakcji).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void fulfil(ReservationSnapshot reservation) {
        repository.findActiveForUser(reservation.userId(), reservation.resourceId(), reservation.range().start(),
                        reservation.range().end())
                .forEach(entry -> entry.fulfil(reservation.reservationId()));
    }

    public record WaitlistHoldReleased(UUID resourceId, TimeRange range) {
    }
}
