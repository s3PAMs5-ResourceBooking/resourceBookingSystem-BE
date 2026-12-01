package pl.rbs.reservations.user.infrastructure;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pl.rbs.reservations.user.domain.AppUser;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    Optional<AppUser> findByKeycloakId(String keycloakId);

    Optional<AppUser> findByIcalToken(String icalToken);

    /** Konto przygotowane zawczasu ({@code keycloak_id = seed:...}) o danym adresie e-mail. */
    Optional<AppUser> findFirstByEmailIgnoreCaseAndKeycloakIdStartingWith(String email, String prefix);

    /** Aktywni administratorzy (wg roli z ich ostatniego tokenu) — adresaci powiadomień o wnioskach. */
    List<AppUser> findByAdminTrueAndBlockedFalse();

    @Query("""
            select u from AppUser u
            where :q is null
               or lower(u.email) like :q
               or lower(coalesce(u.firstName, '')) like :q
               or lower(coalesce(u.lastName, '')) like :q
            order by lower(u.email)""")
    Page<AppUser> search(String q, Pageable pageable);
}
