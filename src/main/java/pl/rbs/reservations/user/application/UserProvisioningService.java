package pl.rbs.reservations.user.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import pl.rbs.reservations.audit.AuditService;
import pl.rbs.reservations.security.JwtUserInfo;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * JIT provisioning: lokalna kopia użytkownika powstaje przy pierwszym żądaniu z tokenem,
 * a przy kolejnych aktualizujemy dane profilu i flagę administratora, jeśli zmieniły się w Keycloak.
 *
 * <p>Celowo bez {@code @Transactional}: wywołanie przed logiką biznesową, aby wyścig dwóch
 * pierwszych żądań (unikalny {@code keycloak_id}) nie unieważnił transakcji biznesowej.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserProvisioningService {

    private final AppUserRepository repository;
    private final AuditService auditService;

    public AppUser provision(JwtUserInfo info) {
        return repository.findByKeycloakId(info.subject())
                .or(() -> claimSeededAccount(info))
                .map(existing -> refreshProfile(existing, info))
                .orElseGet(() -> create(info));
    }

    /**
     * Pierwsze logowanie użytkownika, dla którego konto przygotowano zawczasu (dane demo,
     * {@code keycloak_id = seed:<email>}): przejmuje je, jeśli Keycloak potwierdził adres e-mail.
     * Konta już powiązane z Keycloak nigdy nie są przejmowane.
     */
    private Optional<AppUser> claimSeededAccount(JwtUserInfo info) {
        if (!info.emailVerified() || info.email() == null) {
            return Optional.empty();
        }
        return repository.findFirstByEmailIgnoreCaseAndKeycloakIdStartingWith(info.email(), AppUser.SEED_PREFIX)
                .map(seeded -> {
                    seeded.linkKeycloakAccount(info.subject());
                    log.info("Powiązano przygotowane konto {} ({}) z kontem Keycloak {}", seeded.getId(),
                            info.email(), info.subject());
                    AppUser saved = repository.save(seeded);
                    auditService.record(saved.getId(), "USER_ACCOUNT_LINKED", "USER", saved.getId(),
                            Map.of("keycloakId", info.subject()));
                    return saved;
                });
    }

    private AppUser create(JwtUserInfo info) {
        AppUser user = new AppUser(info.subject(), info.email());
        user.setFirstName(info.firstName());
        user.setLastName(info.lastName());
        user.setAdmin(info.isAdmin());
        try {
            AppUser saved = repository.saveAndFlush(user);
            log.info("Utworzono lokalne konto użytkownika {} ({})", saved.getId(), info.email());
            return saved;
        } catch (DataIntegrityViolationException race) {
            // równoległe pierwsze żądanie tego samego użytkownika zdążyło zapisać wiersz
            return repository.findByKeycloakId(info.subject()).orElseThrow(() -> race);
        }
    }

    private AppUser refreshProfile(AppUser user, JwtUserInfo info) {
        boolean changed = !Objects.equals(user.getEmail(), info.email())
                || !Objects.equals(user.getFirstName(), info.firstName())
                || !Objects.equals(user.getLastName(), info.lastName())
                || user.isAdmin() != info.isAdmin();
        if (!changed) {
            return user;
        }
        if (user.isAdmin() != info.isAdmin()) {
            log.info("Zmiana roli administratora użytkownika {}: {}", user.getId(), info.isAdmin());
        }
        user.setEmail(info.email());
        user.setFirstName(info.firstName());
        user.setLastName(info.lastName());
        user.setAdmin(info.isAdmin());
        return repository.save(user);
    }
}
