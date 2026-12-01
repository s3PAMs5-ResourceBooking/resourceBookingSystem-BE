package pl.rbs.reservations.reservation.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.domain.ReservationStatus;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ReservationRepository extends JpaRepository<Reservation, UUID>, JpaSpecificationExecutor<Reservation> {

    /**
     * Wstępne sprawdzenie kolizji (czytelny komunikat). Ostatecznie chronią więzy EXCLUDE w bazie.
     */
    @Query("""
            select count(r) > 0 from Reservation r
            where r.resource.id = :resourceId
              and r.status in (pl.rbs.reservations.reservation.domain.ReservationStatus.PENDING,
                               pl.rbs.reservations.reservation.domain.ReservationStatus.APPROVED)
              and r.startAt < :end and r.endAt > :start""")
    boolean existsOverlapping(UUID resourceId, Instant start, Instant end);

    @Query("""
            select count(r) > 0 from Reservation r
            where r.resource.id = :resourceId
              and r.id <> :excludedId
              and r.status in (pl.rbs.reservations.reservation.domain.ReservationStatus.PENDING,
                               pl.rbs.reservations.reservation.domain.ReservationStatus.APPROVED)
              and r.startAt < :end and r.endAt > :start""")
    boolean existsOverlappingExcept(UUID resourceId, Instant start, Instant end, UUID excludedId);

    @Query("""
            select r from Reservation r
            where r.resource.id = :resourceId
              and r.status in :statuses
              and r.startAt < :end and r.endAt > :start
            order by r.startAt""")
    List<Reservation> findOverlapping(UUID resourceId, Instant start, Instant end,
                                      Collection<ReservationStatus> statuses);

    @Query("""
            select r from Reservation r
            where r.user.id = :userId
              and r.status in :statuses
              and r.startAt < :end and r.endAt > :start
            order by r.startAt""")
    List<Reservation> findForUser(UUID userId, Instant start, Instant end, Collection<ReservationStatus> statuses);

    List<Reservation> findByStatusAndStartAtLessThanEqual(ReservationStatus status, Instant now);

    /**
     * Zatwierdzone rezerwacje wymagające check-in, dla których minął czas na potwierdzenie:
     * {@code startAt + tolerancja <= teraz} albo rezerwacja już się skończyła.
     */
    @Query("""
            select r from Reservation r
            where r.status = pl.rbs.reservations.reservation.domain.ReservationStatus.APPROVED
              and r.checkInRequired = true
              and r.checkedInAt is null
              and (r.startAt <= :graceLimit or r.endAt <= :now)""")
    List<Reservation> findMissedCheckIns(Instant graceLimit, Instant now);

    List<Reservation> findByResourceIdAndStatusInAndStartAtAfter(UUID resourceId,
                                                                Collection<ReservationStatus> statuses, Instant now);

    List<Reservation> findBySeriesIdAndStatusInAndEndAtAfter(UUID seriesId, Collection<ReservationStatus> statuses,
                                                             Instant now);

    List<Reservation> findBySeriesIdOrderByStartAt(UUID seriesId);
}
