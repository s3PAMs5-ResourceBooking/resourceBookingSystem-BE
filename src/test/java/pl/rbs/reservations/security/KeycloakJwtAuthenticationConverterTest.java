package pl.rbs.reservations.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class KeycloakJwtAuthenticationConverterTest {

    private final KeycloakJwtAuthenticationConverter converter = new KeycloakJwtAuthenticationConverter();

    @Test
    void mapsRealmRolesToSpringAuthorities() {
        Jwt jwt = TestJwts.builder("kc-123")
                .claim("realm_access", Map.of("roles", List.of("USER", "ADMIN", "offline_access")))
                .build();

        AbstractAuthenticationToken token = converter.convert(jwt);

        assertThat(token.getName()).isEqualTo("kc-123");
        assertThat(token.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN", "ROLE_offline_access");
    }

    @Test
    void tokenWithoutRealmAccessHasNoAuthorities() {
        AbstractAuthenticationToken token = converter.convert(TestJwts.builder("kc-1").build());

        assertThat(token.getAuthorities()).isEmpty();
    }
}
