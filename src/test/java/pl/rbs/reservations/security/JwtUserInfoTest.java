package pl.rbs.reservations.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JwtUserInfoTest {

    @Test
    void readsProfileRolesAndGroups() {
        Jwt jwt = TestJwts.builder("kc-1")
                .claim("email", "jan@test.local")
                .claim("given_name", "Jan")
                .claim("family_name", "Testowy")
                .claim("realm_access", Map.of("roles", List.of("USER", "ADMIN")))
                .claim("groups", List.of("/studenci", "kadra"))
                .claim("email_verified", true)
                .build();

        JwtUserInfo info = JwtUserInfo.from(jwt);
        assertThat(info.emailVerified()).isTrue();

        assertThat(info.subject()).isEqualTo("kc-1");
        assertThat(info.email()).isEqualTo("jan@test.local");
        assertThat(info.firstName()).isEqualTo("Jan");
        assertThat(info.lastName()).isEqualTo("Testowy");
        assertThat(info.roles()).containsExactlyInAnyOrder("USER", "ADMIN");
        assertThat(info.groups()).containsExactlyInAnyOrder("/studenci", "/kadra");
        assertThat(info.isAdmin()).isTrue();
    }

    @Test
    void fallsBackToPreferredUsernameWhenEmailMissing() {
        Jwt jwt = TestJwts.builder("kc-2").claim("preferred_username", "github-user").build();

        JwtUserInfo info = JwtUserInfo.from(jwt);

        assertThat(info.email()).isEqualTo("github-user");
        assertThat(info.emailVerified()).isFalse();
        assertThat(info.roles()).isEmpty();
        assertThat(info.groups()).isEmpty();
        assertThat(info.isAdmin()).isFalse();
    }
}
