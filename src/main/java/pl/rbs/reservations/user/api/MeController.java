package pl.rbs.reservations.user.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.security.CurrentUserProvider;

import java.util.Set;
import java.util.UUID;

@Tag(name = "Profil")
@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
public class MeController {

    private final CurrentUserProvider currentUserProvider;

    @Operation(summary = "Profil zalogowanego użytkownika (role i grupy z Keycloak)")
    @GetMapping
    public MeResponse me() {
        CurrentUser user = currentUserProvider.require();
        return new MeResponse(user.id(), user.keycloakId(), user.email(), user.firstName(), user.lastName(),
                user.roles(), user.groups());
    }

    public record MeResponse(UUID id, String keycloakId, String email, String firstName, String lastName,
                             Set<String> roles, Set<String> groups) {
    }
}
