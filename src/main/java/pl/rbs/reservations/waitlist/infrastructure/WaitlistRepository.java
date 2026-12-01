package pl.rbs.reservations.waitlist.infrastructure;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pl.rbs.reservations.waitlist.domain.WaitlistEntry;
import pl.rbs.reservations.waitlist.domain.WaitlistStatus;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WaitlistRepository extends JpaRepository<WaitlistEntry, UUID> {

    /**
     * Pierwszy w kolejce (FIFO) oczekujący, którego termin pokrywa się ze zwolnionym przedziałem
     * i jest teraz w całości wolny. {@code FOR UPDATE SKIP LOCKED}: równoległe procesy pomijają
     * wiersze zablokowane przez innych, więc ten sam wpis nie zostanie powiadomiony dwa razy (ADR-006).
     */
    @Query(value = """
            SELECT w.* FROM waitlist_entry w
            WHERE w.resource_id = :resourceId
              AND w.status = 'WAITING'
              AND w.start_at > CAST(:now AS timestamptz)
              AND tstzrange(w.start_at, w.end_at) && tstzrange(CAST(:start AS timestamptz), CAST(:end AS timestamptz))
              AND NOT EXISTS (
                    SELECT 1 FROM reservation r
                    WHERE r.resource_id = w.resource_id
                      AND r.status IN ('PENDING', 'APPROVED')
                      AND tstzrange(r.start_at, r.end_at) && tstzrange(w.start_at, w.end_at))
              AND NOT EXISTS (
                    SELECT 1 FROM waitlist_entry h
                    WHERE h.resource_id = w.resource_id
                      AND h.status = 'NOTIFIED'
                      AND h.expires_at > CAST(:now AS timestamptz)
                      AND tstzrange(h.start_at, h.end_at) && tstzrange(w.start_at, w.end_at))
            ORDER BY w.created_at ASC
            LIMIT 1
            FOR UPDATE OF w SKIP LOCKED""", nativeQuery = true)
    Optional<WaitlistEntry> lockNextCandidate(UUID resourceId, Instant start, Instant end, Instant now);

    /** Aktywne okna wyłączności innych osób nachodzące na przedział. */
    @Query("""
            select count(w) > 0 from WaitlistEntry w
            where w.resource.id = :resourceId
              and w.status = pl.rbs.reservations.waitlist.domain.WaitlistStatus.NOTIFIED
              and w.expiresAt > :now
              and w.user.id <> :userId
              and w.startAt < :end and w.endAt > :start""")
    boolean existsHeldByOthers(UUID resourceId, Instant start, Instant end, Instant now, UUID userId);

    @Query("""
            select w from WaitlistEntry w
            where w.user.id = :userId and w.resource.id = :resourceId
              and w.status in (pl.rbs.reservations.waitlist.domain.WaitlistStatus.WAITING,
                               pl.rbs.reservations.waitlist.domain.WaitlistStatus.NOTIFIED)
              and w.startAt < :end and w.endAt > :start""")
    List<WaitlistEntry> findActiveForUser(UUID userId, UUID resourceId, Instant start, Instant end);

    @Query("""
            select count(w) > 0 from WaitlistEntry w
            where w.user.id = :userId and w.resource.id = :resourceId
              and w.startAt = :start and w.endAt = :end
              and w.status in (pl.rbs.reservations.waitlist.domain.WaitlistStatus.WAITING,
                               pl.rbs.reservations.waitlist.domain.WaitlistStatus.NOTIFIED)""")
    boolean existsActiveDuplicate(UUID userId, UUID resourceId, Instant start, Instant end);

    /** Miejsce w kolejce: ile aktywnych wpisów na nachodzący termin zapisało się wcześniej. */
    @Query("""
            select count(w) from WaitlistEntry w
            where w.resource.id = :resourceId
              and w.status = pl.rbs.reservations.waitlist.domain.WaitlistStatus.WAITING
              and w.createdAt < :createdAt
              and w.startAt < :end and w.endAt > :start""")
    long countAhead(UUID resourceId, Instant start, Instant end, Instant createdAt);

    List<WaitlistEntry> findByStatusAndExpiresAtLessThanEqual(WaitlistStatus status, Instant now);

    List<WaitlistEntry> findByResourceIdAndStatusIn(UUID resourceId, Collection<WaitlistStatus> statuses);

    List<WaitlistEntry> findByStatusAndStartAtLessThanEqual(WaitlistStatus status, Instant now);

    Page<WaitlistEntry> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    Page<WaitlistEntry> findByResourceIdAndStatusInOrderByCreatedAtAsc(UUID resourceId,
                                                                      Collection<WaitlistStatus> statuses,
                                                                      Pageable pageable);
}
