package pl.rbs.reservations.security;

import java.util.Set;
import java.util.UUID;

/**
 * Zalogowany użytkownik: lokalny identyfikator z {@code app_user} oraz role i grupy z tokenu.
 */
public record CurrentUser(UUID id, String keycloakId, String email, String firstName, String lastName,
                          Set<String> roles, Set<String> groups) {

    public CurrentUser {
        roles = Set.copyOf(roles);
        groups = Set.copyOf(groups);
    }

    public boolean isAdmin() {
        return roles.contains(JwtUserInfo.ROLE_ADMIN);
    }

    public String displayName() {
        if (firstName == null && lastName == null) {
            return email;
        }
        return ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).trim();
    }
}
