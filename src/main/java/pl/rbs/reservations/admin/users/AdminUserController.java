package pl.rbs.reservations.admin.users;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.admin.keycloak.KeycloakAdminClient.KeycloakGroup;
import pl.rbs.reservations.admin.users.AdminUserService.BlockResult;
import pl.rbs.reservations.admin.users.AdminUserService.SyncResult;
import pl.rbs.reservations.common.PageResponse;
import pl.rbs.reservations.common.Paging;
import pl.rbs.reservations.user.domain.AppUser;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Tag(name = "Administracja — użytkownicy")
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService service;

    @Operation(summary = "Lista użytkowników (wyszukiwanie po e-mailu, imieniu, nazwisku)")
    @GetMapping("/users")
    public PageResponse<UserResponse> list(@RequestParam(required = false) String q,
                                           @RequestParam(required = false) Integer page,
                                           @RequestParam(required = false) Integer size) {
        return PageResponse.of(service.search(q, Paging.page(page), Paging.size(size)), UserResponse::from);
    }

    @Operation(summary = "Szczegóły użytkownika")
    @GetMapping("/users/{id}")
    public UserResponse get(@PathVariable UUID id) {
        return UserResponse.from(service.get(id));
    }

    @Operation(summary = "Blokada konta (lokalnie i w Keycloak, z wylogowaniem sesji)")
    @PostMapping("/users/{id}/block")
    public BlockResponse block(@PathVariable UUID id) {
        return BlockResponse.from(service.block(id));
    }

    @Operation(summary = "Odblokowanie konta")
    @PostMapping("/users/{id}/unblock")
    public BlockResponse unblock(@PathVariable UUID id) {
        return BlockResponse.from(service.unblock(id));
    }

    @Operation(summary = "Grupy użytkownika w Keycloak")
    @GetMapping("/users/{id}/groups")
    public List<KeycloakGroup> groups(@PathVariable UUID id) {
        return service.groupsOf(id);
    }

    @Operation(summary = "Przydział do grupy uprawnień (np. /pracownicy)")
    @PostMapping("/users/{id}/groups")
    public List<KeycloakGroup> addGroup(@PathVariable UUID id, @Valid @RequestBody GroupRequest request) {
        return service.addToGroup(id, request.path());
    }

    @Operation(summary = "Usunięcie z grupy uprawnień")
    @DeleteMapping("/users/{id}/groups")
    public List<KeycloakGroup> removeGroup(@PathVariable UUID id, @RequestParam String path) {
        return service.removeFromGroup(id, path);
    }

    @Operation(summary = "Dostępne grupy uprawnień z Keycloak")
    @GetMapping("/groups")
    public List<KeycloakGroup> availableGroups() {
        return service.availableGroups();
    }

    @Operation(summary = "Import/aktualizacja kont z Keycloak")
    @PostMapping("/users/sync")
    public SyncResult sync() {
        return service.synchronize();
    }

    public record GroupRequest(@NotBlank String path) {
    }

    /**
     * @param admin rola ADMIN wg ostatniego logowania użytkownika (źródłem prawdy pozostaje Keycloak)
     */
    public record UserResponse(UUID id, String keycloakId, String email, String firstName, String lastName,
                               boolean blocked, boolean admin, Instant createdAt) {
        static UserResponse from(AppUser u) {
            return new UserResponse(u.getId(), u.getKeycloakId(), u.getEmail(), u.getFirstName(), u.getLastName(),
                    u.isBlocked(), u.isAdmin(), u.getCreatedAt());
        }
    }

    public record BlockResponse(UserResponse user, boolean keycloakSynced) {
        static BlockResponse from(BlockResult result) {
            return new BlockResponse(UserResponse.from(result.user()), result.keycloakSynced());
        }
    }
}
