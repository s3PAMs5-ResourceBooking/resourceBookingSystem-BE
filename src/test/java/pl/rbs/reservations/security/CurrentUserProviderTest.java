package pl.rbs.reservations.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.user.application.UserProvisioningService;
import pl.rbs.reservations.user.domain.AppUser;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CurrentUserProviderTest {

    private final UserProvisioningService provisioning = mock(UserProvisioningService.class);
    private final CurrentUserProvider provider = new CurrentUserProvider(provisioning);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void buildsCurrentUserFromTokenAndLocalAccount() {
        AppUser user = user(false);
        when(provisioning.provision(any())).thenReturn(user);
        authenticate(TestJwts.builder("kc-1")
                .claim("email", "jan@test.local")
                .claim("realm_access", Map.of("roles", List.of("USER")))
                .claim("groups", List.of("/studenci"))
                .build());

        CurrentUser current = provider.require();

        assertThat(current.id()).isEqualTo(user.getId());
        assertThat(current.roles()).containsExactly("USER");
        assertThat(current.groups()).containsExactly("/studenci");
        assertThat(current.isAdmin()).isFalse();
    }

    @Test
    void blockedAccountIsRejectedEvenWithValidToken() {
        when(provisioning.provision(any())).thenReturn(user(true));
        authenticate(TestJwts.builder("kc-1").build());

        assertThatThrownBy(provider::require)
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("USER_BLOCKED");
    }

    @Test
    void anonymousRequestHasNoCurrentUser() {
        assertThat(provider.find()).isEmpty();
        assertThatThrownBy(provider::require).isInstanceOf(ApiException.class);
    }

    @Test
    void nonJwtAuthenticationIsIgnored() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("x", "y"));

        assertThat(provider.find()).isEmpty();
    }

    private static void authenticate(Jwt jwt) {
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private static AppUser user(boolean blocked) {
        AppUser user = new AppUser("kc-1", "jan@test.local");
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        user.setBlocked(blocked);
        return user;
    }
}
