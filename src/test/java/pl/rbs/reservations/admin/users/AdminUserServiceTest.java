package pl.rbs.reservations.admin.users;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import pl.rbs.reservations.admin.keycloak.KeycloakAdminClient;
import pl.rbs.reservations.admin.keycloak.KeycloakAdminClient.KeycloakGroup;
import pl.rbs.reservations.admin.keycloak.KeycloakAdminClient.KeycloakUser;
import pl.rbs.reservations.admin.users.AdminUserService.BlockResult;
import pl.rbs.reservations.admin.users.AdminUserService.SyncResult;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.testsupport.Fixtures;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminUserServiceTest {

    private final AppUserRepository repository = mock(AppUserRepository.class);
    private final KeycloakAdminClient keycloak = mock(KeycloakAdminClient.class);
    private final AdminUserService service = new AdminUserService(repository, keycloak);

    private final AppUser user = Fixtures.appUser(Fixtures.user());

    @Test
    void blockingDisablesAccountLocallyAndInKeycloak() {
        when(repository.findById(user.getId())).thenReturn(Optional.of(user));

        BlockResult result = service.block(user.getId());

        assertThat(user.isBlocked()).isTrue();
        assertThat(result.keycloakSynced()).isTrue();
        verify(keycloak).setEnabled(user.getKeycloakId(), false);
        verify(keycloak).logout(user.getKeycloakId());
    }

    @Test
    void blockingWorksLocallyWhenKeycloakIsDown() {
        when(repository.findById(user.getId())).thenReturn(Optional.of(user));
        doThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "KEYCLOAK_UNAVAILABLE", "x", "x"))
                .when(keycloak).setEnabled(anyString(), any(Boolean.class));

        BlockResult result = service.block(user.getId());

        assertThat(user.isBlocked()).isTrue();
        assertThat(result.keycloakSynced()).isFalse();
    }

    @Test
    void unblockingEnablesAccount() {
        user.setBlocked(true);
        when(repository.findById(user.getId())).thenReturn(Optional.of(user));

        service.unblock(user.getId());

        assertThat(user.isBlocked()).isFalse();
        verify(keycloak).setEnabled(user.getKeycloakId(), true);
    }

    @Test
    void addsUserToGroupResolvedByPath() {
        when(repository.findById(user.getId())).thenReturn(Optional.of(user));
        when(keycloak.groups()).thenReturn(List.of(new KeycloakGroup("g1", "studenci", "/studenci"),
                new KeycloakGroup("g2", "pracownicy", "/pracownicy")));

        service.addToGroup(user.getId(), "/pracownicy");

        verify(keycloak).addToGroup(user.getKeycloakId(), "g2");
    }

    @Test
    void unknownGroupIsNotFound() {
        when(repository.findById(user.getId())).thenReturn(Optional.of(user));
        when(keycloak.groups()).thenReturn(List.of());

        assertThatThrownBy(() -> service.addToGroup(user.getId(), "/kadra")).extracting("code")
                .isEqualTo("GROUP_NOT_FOUND");
    }

    @Test
    void unknownUserIsNotFound() {
        assertThatThrownBy(() -> service.block(user.getId())).extracting("code").isEqualTo("USER_NOT_FOUND");
        verify(keycloak, never()).setEnabled(anyString(), any(Boolean.class));
    }

    @Test
    void synchronizationPagesThroughKeycloakUsers() {
        List<KeycloakUser> fullPage = IntStream.range(0, AdminUserService.SYNC_PAGE)
                .mapToObj(i -> new KeycloakUser("kc-" + i, "u" + i + "@test.local", "U", "" + i, true))
                .toList();
        List<KeycloakUser> lastPage = List.of(
                new KeycloakUser(user.getKeycloakId(), "nowy@test.local", "Jan", "Testowy", false),
                new KeycloakUser("kc-noemail", null, null, null, true));
        when(keycloak.users(0, AdminUserService.SYNC_PAGE)).thenReturn(fullPage);
        when(keycloak.users(AdminUserService.SYNC_PAGE, AdminUserService.SYNC_PAGE)).thenReturn(lastPage);
        when(repository.findByKeycloakId(anyString())).thenReturn(Optional.empty());
        when(repository.findByKeycloakId(user.getKeycloakId())).thenReturn(Optional.of(user));

        SyncResult result = service.synchronize();

        assertThat(result).isEqualTo(new SyncResult(AdminUserService.SYNC_PAGE, 1));
        assertThat(user.getEmail()).isEqualTo("nowy@test.local");
        assertThat(user.isBlocked()).isTrue();
        verify(repository, times(AdminUserService.SYNC_PAGE + 1)).save(any());
    }

    @Test
    void emptyKeycloakSyncsNothing() {
        when(keycloak.users(0, AdminUserService.SYNC_PAGE)).thenReturn(Collections.emptyList());

        assertThat(service.synchronize()).isEqualTo(new SyncResult(0, 0));
    }

    @Test
    void synchronizationLinksVerifiedSeededAccount() {
        AppUser seeded = new AppUser(
                "seed:user@test.local", "user@test.local");

        when(keycloak.users(0, AdminUserService.SYNC_PAGE))
                .thenReturn(List.of(new KeycloakUser(
                        "kc-jan", "user@test.local",
                        "Jan", "Testowy", true, true)));

        when(repository
                .findFirstByEmailIgnoreCaseAndKeycloakIdStartingWith(
                        "user@test.local", AppUser.SEED_PREFIX))
                .thenReturn(Optional.of(seeded));

        assertThat(service.synchronize())
                .isEqualTo(new SyncResult(0, 1));

        assertThat(seeded.getKeycloakId()).isEqualTo("kc-jan");
        verify(repository).save(seeded);
    }

    @Test
    void synchronizationDoesNotLinkUnverifiedAccount() {
        when(keycloak.users(0, AdminUserService.SYNC_PAGE))
                .thenReturn(List.of(new KeycloakUser(
                        "kc-jan", "user@test.local",
                        "Jan", "Testowy", true, false)));

        assertThat(service.synchronize())
                .isEqualTo(new SyncResult(1, 0));

        verify(repository, never())
                .findFirstByEmailIgnoreCaseAndKeycloakIdStartingWith(
                        anyString(), anyString());
    }
}
