package pl.rbs.reservations.resource.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pl.rbs.reservations.resource.domain.Resource;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ResourceRepository extends JpaRepository<Resource, UUID> {

    boolean existsByTypeId(UUID typeId);

    List<Resource> findAllByTypeId(UUID typeId);

    @Query("select r from Resource r join fetch r.type where r.id in :ids")
    List<Resource> findAllWithTypeByIdIn(Collection<UUID> ids);

    @Query("select r from Resource r join fetch r.type where r.id = :id")
    Optional<Resource> findWithTypeById(UUID id);

    /**
     * Zasób do walidacji rezerwacji. Bez blokady pesymistycznej: brak kolizji gwarantują więzy
     * EXCLUDE w bazie (ADR-001), a {@code FOR SHARE} nie działa z kolekcjami ładowanymi złączeniem.
     */
    @Query("select r from Resource r join fetch r.type where r.id = :id")
    Optional<Resource> findForReservation(UUID id);
}
