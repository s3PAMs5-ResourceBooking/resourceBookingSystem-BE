package pl.rbs.reservations.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Dane tożsamości odczytane z tokenu Keycloak.
 *
 * @param subject    claim {@code sub} — stały identyfikator użytkownika w Keycloak
 * @param roles      role realmu ({@code realm_access.roles}), np. {@code USER}, {@code ADMIN}
 * @param groups     ścieżki grup (claim {@code groups}), np. {@code /studenci}
 */
public record JwtUserInfo(String subject, String email, String firstName, String lastName,
                          Set<String> roles, Set<String> groups, boolean emailVerified) {

    public static final String ROLE_ADMIN = "ADMIN";

    public JwtUserInfo {
        roles = Set.copyOf(roles);
        groups = Set.copyOf(groups);
    }

    /** Tożsamość bez potwierdzonego adresu e-mail. */
    public JwtUserInfo(String subject, String email, String firstName, String lastName, Set<String> roles,
                       Set<String> groups) {
        this(subject, email, firstName, lastName, roles, groups, false);
    }

    public static JwtUserInfo from(Jwt jwt) {
        String email = jwt.getClaimAsString("email");
        if (email == null) {
            email = jwt.getClaimAsString("preferred_username");
        }
        return new JwtUserInfo(
                jwt.getSubject(),
                email == null ? jwt.getSubject() : email,
                jwt.getClaimAsString("given_name"),
                jwt.getClaimAsString("family_name"),
                realmRoles(jwt),
                groups(jwt),
                Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")));
    }

    public boolean isAdmin() {
        return roles.contains(ROLE_ADMIN);
    }

    static Set<String> realmRoles(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        roles.forEach(role -> result.add(String.valueOf(role)));
        return result;
    }

    static Set<String> groups(Jwt jwt) {
        Object claim = jwt.getClaims().get("groups");
        if (!(claim instanceof Collection<?> groups)) {
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (Object group : groups) {
            String path = String.valueOf(group);
            // mapper Keycloak może być skonfigurowany bez pełnej ścieżki — normalizujemy do "/nazwa"
            result.add(path.startsWith("/") ? path : "/" + path);
        }
        return result;
    }
}
