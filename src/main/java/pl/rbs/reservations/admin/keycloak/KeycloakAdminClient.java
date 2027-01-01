package pl.rbs.reservations.admin.keycloak;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Operacje na kontach w Keycloak wykonywane przez konto serwisowe
 * {@code reservation-backend}
 * (role realm-management: manage-users, view-users, query-groups, view-events).
 */
public interface KeycloakAdminClient {

    void setEnabled(String keycloakId, boolean enabled);

    /** Unieważnia sesje użytkownika (wylogowanie ze wszystkich urządzeń). */
    void logout(String keycloakId);

    List<KeycloakGroup> groups();

    List<KeycloakGroup> userGroups(String keycloakId);

    void addToGroup(String keycloakId, String groupId);

    void removeFromGroup(String keycloakId, String groupId);

    List<KeycloakUser> users(int first, int max);

    List<LoginEvent> loginEvents(int first, int max, String keycloakId);

    record KeycloakGroup(String id, String name, String path) {
    }

    record KeycloakUser(
            String id,
            String email,
            String firstName,
            String lastName,
            boolean enabled,
            boolean emailVerified) {

        public KeycloakUser(String id, String email, String firstName,
                String lastName, boolean enabled) {
            this(id, email, firstName, lastName, enabled, false);
        }
    }

    record LoginEvent(Instant time, String type, String userId, String ipAddress, String clientId, String error,
            Map<String, String> details) {
    }
}
