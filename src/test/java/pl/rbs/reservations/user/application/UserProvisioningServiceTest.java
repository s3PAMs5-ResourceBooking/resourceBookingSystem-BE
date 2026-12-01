package pl.rbs.reservations.user.application;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import pl.rbs.reservations.audit.AuditService;
import pl.rbs.reservations.security.JwtUserInfo;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserProvisioningServiceTest {

    private final AppUserRepository repository = mock(AppUserRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final UserProvisioningService service = new UserProvisioningService(repository, audit);

    private final JwtUserInfo info = new JwtUserInfo("kc-1", "jan@test.local", "Jan", "Testowy",
            Set.of("USER"), Set.of("/studenci"));

    @Test
    void createsLocalAccountOnFirstRequest() {
        when(repository.findByKeycloakId("kc-1")).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        AppUser user = service.provision(info);

        assertThat(user.getKeycloakId()).isEqualTo("kc-1");
        assertThat(user.getEmail()).isEqualTo("jan@test.local");
        assertThat(user.getFirstName()).isEqualTo("Jan");
        assertThat(user.getLastName()).isEqualTo("Testowy");
    }

    @Test
    void returnsExistingAccountWithoutWriteWhenProfileUnchanged() {
        AppUser existing = new AppUser("kc-1", "jan@test.local");
        existing.setFirstName("Jan");
        existing.setLastName("Testowy");
        when(repository.findByKeycloakId("kc-1")).thenReturn(Optional.of(existing));

        assertThat(service.provision(info)).isSameAs(existing);
        verify(repository, never()).save(any());
    }

    @Test
    void refreshesProfileChangedInKeycloak() {
        AppUser existing = new AppUser("kc-1", "old@test.local");
        when(repository.findByKeycloakId("kc-1")).thenReturn(Optional.of(existing));
        when(repository.save(existing)).thenReturn(existing);

        AppUser user = service.provision(info);

        assertThat(user.getEmail()).isEqualTo("jan@test.local");
        assertThat(user.getFirstName()).isEqualTo("Jan");
        verify(repository).save(existing);
    }

    @Test
    void newAdminAccountGetsAdminFlag() {
        when(repository.findByKeycloakId("kc-adm")).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        AppUser user = service.provision(new JwtUserInfo("kc-adm", "a@test.local", "Anna", "Admin",
                Set.of("USER", "ADMIN"), Set.of()));

        assertThat(user.isAdmin()).isTrue();
        assertThat(service.provision(info).isAdmin()).isFalse();
    }

    @Test
    void roleGrantedInKeycloakIsCopiedOnNextRequest() {
        AppUser existing = new AppUser("kc-1", "jan@test.local");
        existing.setFirstName("Jan");
        existing.setLastName("Testowy");
        when(repository.findByKeycloakId("kc-1")).thenReturn(Optional.of(existing));
        when(repository.save(existing)).thenReturn(existing);

        service.provision(new JwtUserInfo("kc-1", "jan@test.local", "Jan", "Testowy", Set.of("USER", "ADMIN"),
                Set.of()));

        assertThat(existing.isAdmin()).isTrue();
        verify(repository).save(existing);
    }

    @Test
    void roleRevokedInKeycloakIsRemovedOnNextRequest() {
        AppUser existing = new AppUser("kc-1", "jan@test.local");
        existing.setFirstName("Jan");
        existing.setLastName("Testowy");
        existing.setAdmin(true);
        when(repository.findByKeycloakId("kc-1")).thenReturn(Optional.of(existing));
        when(repository.save(existing)).thenReturn(existing);

        service.provision(info);

        assertThat(existing.isAdmin()).isFalse();
    }

    @Test
    void firstLoginWithVerifiedEmailClaimsSeededAccount() {
        AppUser seeded = new AppUser("seed:admin@test.local", "admin@test.local");
        seeded.setAdmin(true);
        when(repository.findByKeycloakId("kc-real")).thenReturn(Optional.empty());
        when(repository.findFirstByEmailIgnoreCaseAndKeycloakIdStartingWith("Admin@test.local", "seed:"))
                .thenReturn(Optional.of(seeded));
        when(repository.save(seeded)).thenReturn(seeded);

        AppUser user = service.provision(new JwtUserInfo("kc-real", "Admin@test.local", "Anna", "Admin",
                Set.of("USER", "ADMIN"), Set.of(), true));

        assertThat(user).isSameAs(seeded);
        assertThat(user.getKeycloakId()).isEqualTo("kc-real");
        assertThat(user.isSeeded()).isFalse();
        assertThat(user.isAdmin()).isTrue();
        verify(repository, never()).saveAndFlush(any());
        verify(audit).record(eq(seeded.getId()), eq("USER_ACCOUNT_LINKED"), eq("USER"), eq(seeded.getId()),
                anyMap());
    }

    @Test
    void unverifiedEmailNeverClaimsSeededAccount() {
        when(repository.findByKeycloakId("kc-x")).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        AppUser user = service.provision(new JwtUserInfo("kc-x", "admin@test.local", null, null, Set.of("USER"),
                Set.of(), false));

        assertThat(user.getKeycloakId()).isEqualTo("kc-x");
        verify(repository, never()).findFirstByEmailIgnoreCaseAndKeycloakIdStartingWith(any(), any());
    }

    @Test
    void adminFlagFollowsTokenAfterClaim() {
        AppUser seeded = new AppUser("seed:admin@test.local", "admin@test.local");
        seeded.setAdmin(true);
        when(repository.findByKeycloakId("kc-real")).thenReturn(Optional.empty());
        when(repository.findFirstByEmailIgnoreCaseAndKeycloakIdStartingWith(any(), any()))
                .thenReturn(Optional.of(seeded));
        when(repository.save(seeded)).thenReturn(seeded);

        // konto w Keycloak założone bez roli ADMIN
        service.provision(new JwtUserInfo("kc-real", "admin@test.local", null, null, Set.of("USER"), Set.of(), true));

        assertThat(seeded.isAdmin()).isFalse();
    }

    @Test
    void concurrentFirstRequestReadsRowCreatedByOtherThread() {
        AppUser createdByOther = new AppUser("kc-1", "jan@test.local");
        when(repository.findByKeycloakId("kc-1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(createdByOther));
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));

        assertThat(service.provision(info)).isSameAs(createdByOther);
    }
}
