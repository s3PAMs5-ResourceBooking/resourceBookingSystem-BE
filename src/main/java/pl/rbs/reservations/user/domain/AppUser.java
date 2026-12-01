package pl.rbs.reservations.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * Lokalna kopia użytkownika z Keycloak (claim {@code sub} → {@code keycloakId}).
 * Wiersz zakładany przy pierwszym żądaniu użytkownika (JIT provisioning, etap 2).
 */
@Entity
@Table(name = "app_user")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /**
     * Prefiks konta przygotowanego zawczasu (dane demo), zanim użytkownik istnieje w Keycloak:
     * {@code seed:<email>}. Przy pierwszym logowaniu zastępowany prawdziwym {@code sub}.
     */
    public static final String SEED_PREFIX = "seed:";

    @Column(name = "keycloak_id", nullable = false, unique = true, length = 64)
    private String keycloakId;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(name = "first_name", length = 100)
    private String firstName;

    @Column(name = "last_name", length = 100)
    private String lastName;

    @Column(nullable = false)
    private boolean blocked;

    /** Kopia roli ADMIN z ostatniego tokenu użytkownika (źródłem prawdy pozostaje Keycloak). */
    @Column(name = "is_admin", nullable = false)
    private boolean admin;

    @Column(name = "ical_token", unique = true, length = 64)
    private String icalToken;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public AppUser(String keycloakId, String email) {
        this.keycloakId = keycloakId;
        this.email = email;
    }

    public boolean isSeeded() {
        return keycloakId.startsWith(SEED_PREFIX);
    }

    /** Powiązanie konta przygotowanego zawczasu z prawdziwym kontem Keycloak. */
    public void linkKeycloakAccount(String subject) {
        if (!isSeeded()) {
            throw new IllegalStateException("Konto " + id + " jest już powiązane z Keycloak.");
        }
        this.keycloakId = subject;
    }
}
