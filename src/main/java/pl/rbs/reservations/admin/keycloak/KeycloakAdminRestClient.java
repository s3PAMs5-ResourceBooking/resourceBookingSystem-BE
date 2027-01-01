package pl.rbs.reservations.admin.keycloak;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.config.AppProperties;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Klient Keycloak Admin REST API oparty o {@link RestClient} — bez ciężkiej
 * biblioteki
 * keycloak-admin-client (konflikt RESTEasy/Jackson z Spring Boot 4).
 * Token konta serwisowego (client credentials) jest buforowany do chwili
 * wygaśnięcia.
 */
@Slf4j
@Component
public class KeycloakAdminRestClient implements KeycloakAdminClient {

    private final AppProperties.Admin config;
    private final RestClient http;
    private final Clock clock;
    private String cachedToken;
    private Instant tokenExpiresAt = Instant.EPOCH;

    public KeycloakAdminRestClient(AppProperties properties, RestClient.Builder builder, Clock clock) {
        this.config = properties.keycloak().admin();
        this.http = builder.baseUrl(config.serverUrl()).build();
        this.clock = clock;
    }

    @Override
    public void setEnabled(String keycloakId, boolean enabled) {
        call(() -> http.put().uri(adminPath("/users/{id}"), keycloakId)
                .header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("enabled", enabled))
                .retrieve().toBodilessEntity());
    }

    @Override
    public void logout(String keycloakId) {
        call(() -> http.post().uri(adminPath("/users/{id}/logout"), keycloakId)
                .header("Authorization", bearer())
                .retrieve().toBodilessEntity());
    }

    @Override
    public List<KeycloakGroup> groups() {
        List<Map<String, Object>> raw = call(() -> http.get().uri(adminPath("/groups?briefRepresentation=false"))
                .header("Authorization", bearer())
                .retrieve().body(new ParameterizedTypeReference<List<Map<String, Object>>>() {
                }));
        List<KeycloakGroup> result = new ArrayList<>();
        flattenGroups(raw, result);
        return result;
    }

    @Override
    public List<KeycloakGroup> userGroups(String keycloakId) {
        List<Map<String, Object>> raw = call(() -> http.get().uri(adminPath("/users/{id}/groups"), keycloakId)
                .header("Authorization", bearer())
                .retrieve().body(new ParameterizedTypeReference<List<Map<String, Object>>>() {
                }));
        return raw == null ? List.of() : raw.stream().map(KeycloakAdminRestClient::toGroup).toList();
    }

    @Override
    public void addToGroup(String keycloakId, String groupId) {
        call(() -> http.put().uri(adminPath("/users/{id}/groups/{groupId}"), keycloakId, groupId)
                .header("Authorization", bearer())
                .retrieve().toBodilessEntity());
    }

    @Override
    public void removeFromGroup(String keycloakId, String groupId) {
        call(() -> http.delete().uri(adminPath("/users/{id}/groups/{groupId}"), keycloakId, groupId)
                .header("Authorization", bearer())
                .retrieve().toBodilessEntity());
    }

    @Override
    public List<KeycloakUser> users(int first, int max) {
        List<Map<String, Object>> raw = call(() -> http.get()
                .uri(adminPath("/users?first={first}&max={max}&briefRepresentation=false"), first, max)
                .header("Authorization", bearer())
                .retrieve().body(new ParameterizedTypeReference<List<Map<String, Object>>>() {
                }));
        if (raw == null) {
            return List.of();
        }
        return raw.stream()
                .filter(u -> !String.valueOf(u.get("username")).startsWith("service-account-"))
                .map(u -> new KeycloakUser(str(u, "id"), str(u, "email"), str(u, "firstName"), str(u, "lastName"),
                        Boolean.TRUE.equals(u.get("enabled")),
                        Boolean.TRUE.equals(u.get("emailVerified"))))
                .toList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<LoginEvent> loginEvents(int first, int max, String keycloakId) {
        String uri = adminPath("/events?type=LOGIN&type=LOGIN_ERROR&type=LOGOUT&first={first}&max={max}")
                + (keycloakId == null ? "" : "&user={user}");
        Object[] variables = keycloakId == null ? new Object[] { first, max } : new Object[] { first, max, keycloakId };
        List<Map<String, Object>> raw = call(() -> http.get().uri(uri, variables)
                .header("Authorization", bearer())
                .retrieve().body(new ParameterizedTypeReference<List<Map<String, Object>>>() {
                }));
        if (raw == null) {
            return List.of();
        }
        return raw.stream().map(e -> new LoginEvent(
                e.get("time") instanceof Number n ? Instant.ofEpochMilli(n.longValue()) : null,
                str(e, "type"), str(e, "userId"), str(e, "ipAddress"), str(e, "clientId"), str(e, "error"),
                e.get("details") instanceof Map<?, ?> d ? (Map<String, String>) d : Map.of()))
                .toList();
    }

    synchronized String bearer() {
        Instant now = clock.instant();
        if (cachedToken == null || !now.isBefore(tokenExpiresAt)) {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", config.clientId());
            form.add("client_secret", config.clientSecret());
            Map<String, Object> token = call(() -> http.post()
                    .uri("/realms/{realm}/protocol/openid-connect/token", config.realm())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve().body(new ParameterizedTypeReference<Map<String, Object>>() {
                    }));
            if (token == null || token.get("access_token") == null) {
                throw unavailable(null);
            }
            cachedToken = String.valueOf(token.get("access_token"));
            long expiresIn = token.get("expires_in") instanceof Number n ? n.longValue() : 60;
            // odśwież 30 s przed wygaśnięciem
            tokenExpiresAt = now.plusSeconds(Math.max(expiresIn - 30, 5));
        }
        return "Bearer " + cachedToken;
    }

    private String adminPath(String path) {
        return "/admin/realms/" + config.realm() + path;
    }

    private <T> T call(Supplier<T> request) {
        if (!config.enabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.KEYCLOAK_UNAVAILABLE,
                    "Integracja z Keycloak wyłączona",
                    "Integracja z Keycloak Admin API jest wyłączona w konfiguracji.");
        }
        try {
            return request.get();
        } catch (RestClientException ex) {
            log.warn("Błąd wywołania Keycloak Admin API: {}", ex.getMessage());
            throw unavailable(ex);
        }
    }

    private static ApiException unavailable(Exception cause) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.KEYCLOAK_UNAVAILABLE,
                "Keycloak niedostępny", "Nie udało się wykonać operacji w Keycloak"
                        + (cause == null ? "." : ": " + cause.getMessage()));
    }

    @SuppressWarnings("unchecked")
    private static void flattenGroups(Collection<Map<String, Object>> groups, List<KeycloakGroup> out) {
        if (groups == null) {
            return;
        }
        for (Map<String, Object> group : groups) {
            out.add(toGroup(group));
            if (group.get("subGroups") instanceof Collection<?> sub) {
                flattenGroups((Collection<Map<String, Object>>) sub, out);
            }
        }
    }

    private static KeycloakGroup toGroup(Map<String, Object> raw) {
        return new KeycloakGroup(str(raw, "id"), str(raw, "name"), str(raw, "path"));
    }

    private static String str(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
