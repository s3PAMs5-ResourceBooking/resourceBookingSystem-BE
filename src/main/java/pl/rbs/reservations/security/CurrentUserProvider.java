package pl.rbs.reservations.security;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.user.application.UserProvisioningService;
import pl.rbs.reservations.user.domain.AppUser;

import java.util.Optional;

/**
 * Wyznacza zalogowanego użytkownika z tokenu JWT. Przy pierwszym żądaniu zakłada wiersz
 * {@code app_user} (JIT provisioning). Konto zablokowane lokalnie dostaje 403 nawet z ważnym tokenem.
 */
@Component
@RequiredArgsConstructor
public class CurrentUserProvider {

    private final UserProvisioningService provisioningService;

    public CurrentUser require() {
        return find().orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                "Brak uwierzytelnienia", "To żądanie wymaga zalogowania."));
    }

    /**
     * Użytkownik, jeśli żądanie niesie token; puste dla endpointów publicznych wywołanych anonimowo.
     */
    public Optional<CurrentUser> find() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuth)) {
            return Optional.empty();
        }
        JwtUserInfo info = JwtUserInfo.from(jwtAuth.getToken());
        AppUser user = provisioningService.provision(info);
        if (user.isBlocked()) {
            throw ApiException.forbidden(ErrorCodes.USER_BLOCKED, "Konto zostało zablokowane przez administratora.");
        }
        return Optional.of(new CurrentUser(user.getId(), user.getKeycloakId(), user.getEmail(),
                user.getFirstName(), user.getLastName(), info.roles(), info.groups()));
    }
}
