package pl.rbs.reservations.admin.users;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.rbs.reservations.admin.keycloak.KeycloakAdminClient;
import pl.rbs.reservations.admin.keycloak.KeycloakAdminClient.KeycloakGroup;
import pl.rbs.reservations.admin.keycloak.KeycloakAdminClient.KeycloakUser;
import pl.rbs.reservations.audit.Audited;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Zarządzanie użytkownikami (F15): blokady, grupy uprawnień, synchronizacja z
 * Keycloak.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserService {

    static final int SYNC_PAGE = 100;

    private final AppUserRepository repository;
    private final KeycloakAdminClient keycloak;

    @Transactional(readOnly = true)
    public Page<AppUser> search(String query, int page, int size) {
        String pattern = query == null || query.isBlank() ? null : "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
        return repository.search(pattern, PageRequest.of(page, size));
    }

    @Transactional(readOnly = true)
    public AppUser get(UUID id) {
        return repository.findById(id).orElseThrow(() -> ApiException.notFound(ErrorCodes.USER_NOT_FOUND,
                "Nie znaleziono użytkownika " + id + "."));
    }

    /**
     * Blokada działa natychmiast lokalnie (403 mimo ważnego tokenu) oraz w Keycloak
     * (brak logowania
     * i unieważnione sesje). Gdy Keycloak jest niedostępny, blokada lokalna i tak
     * obowiązuje.
     */
    @Audited(action = "USER_BLOCKED", entityType = "USER")
    @Transactional
    public BlockResult block(UUID id) {
        AppUser user = get(id);
        user.setBlocked(true);
        boolean synced = tryKeycloak(() -> {
            keycloak.setEnabled(user.getKeycloakId(), false);
            keycloak.logout(user.getKeycloakId());
        });
        return new BlockResult(user, synced);
    }

    @Audited(action = "USER_UNBLOCKED", entityType = "USER")
    @Transactional
    public BlockResult unblock(UUID id) {
        AppUser user = get(id);
        user.setBlocked(false);
        boolean synced = tryKeycloak(() -> keycloak.setEnabled(user.getKeycloakId(), true));
        return new BlockResult(user, synced);
    }

    public List<KeycloakGroup> availableGroups() {
        return keycloak.groups();
    }

    @Transactional(readOnly = true)
    public List<KeycloakGroup> groupsOf(UUID id) {
        return keycloak.userGroups(get(id).getKeycloakId());
    }

    @Audited(action = "USER_GROUP_ADDED", entityType = "USER")
    @Transactional(readOnly = true)
    public List<KeycloakGroup> addToGroup(UUID id, String groupPath) {
        AppUser user = get(id);
        keycloak.addToGroup(user.getKeycloakId(), groupByPath(groupPath).id());
        return keycloak.userGroups(user.getKeycloakId());
    }

    @Audited(action = "USER_GROUP_REMOVED", entityType = "USER")
    @Transactional(readOnly = true)
    public List<KeycloakGroup> removeFromGroup(UUID id, String groupPath) {
        AppUser user = get(id);
        keycloak.removeFromGroup(user.getKeycloakId(), groupByPath(groupPath).id());
        return keycloak.userGroups(user.getKeycloakId());
    }

    /**
     * Import kont z Keycloak (także tych, które jeszcze nie zalogowały się do
     * aplikacji).
     */
    @Audited(action = "USERS_SYNCHRONIZED", entityType = "USER")
    @Transactional
    public SyncResult synchronize() {
        int created = 0;
        int updated = 0;
        for (int first = 0;; first += SYNC_PAGE) {
            List<KeycloakUser> page = keycloak.users(first, SYNC_PAGE);
            for (KeycloakUser kcUser : page) {
                if (kcUser.email() == null) {
                    continue;
                }
                AppUser user = repository.findByKeycloakId(kcUser.id()).orElse(null);
                if (user == null && kcUser.emailVerified()) {
                    user = repository
                            .findFirstByEmailIgnoreCaseAndKeycloakIdStartingWith(
                                    kcUser.email(), AppUser.SEED_PREFIX)
                            .orElse(null);

                    if (user != null) {
                        user.linkKeycloakAccount(kcUser.id());
                    }
                }
                if (user == null) {
                    user = new AppUser(kcUser.id(), kcUser.email());
                    created++;
                } else {
                    updated++;
                }
                user.setEmail(kcUser.email());
                user.setFirstName(kcUser.firstName());
                user.setLastName(kcUser.lastName());
                user.setBlocked(!kcUser.enabled());
                repository.save(user);
            }
            if (page.size() < SYNC_PAGE) {
                break;
            }
        }
        return new SyncResult(created, updated);
    }

    private KeycloakGroup groupByPath(String path) {
        return keycloak.groups().stream()
                .filter(group -> group.path().equals(path))
                .findFirst()
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.GROUP_NOT_FOUND,
                        "Grupa " + path + " nie istnieje w Keycloak."));
    }

    private boolean tryKeycloak(Runnable action) {
        try {
            action.run();
            return true;
        } catch (ApiException ex) {
            log.warn("Zmiana zapisana lokalnie, ale nie w Keycloak: {}", ex.getMessage());
            return false;
        }
    }

    public record BlockResult(AppUser user, boolean keycloakSynced) {
        public UUID id() {
            return user.getId();
        }
    }

    public record SyncResult(int created, int updated) {
    }
}
