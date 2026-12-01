package pl.rbs.reservations.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityConfigTest {

    private static final String ISSUER = "http://localhost:8180/realms/reservations";
    private final OAuth2TokenValidator<Jwt> validator = SecurityConfig.tokenValidator(ISSUER, "reservation-backend");

    @Test
    void acceptsTokenWithIssuerAndAudience() {
        assertThat(validator.validate(token(ISSUER, List.of("reservation-backend", "account"))).hasErrors()).isFalse();
    }

    @Test
    void rejectsTokenForAnotherAudience() {
        assertThat(validator.validate(token(ISSUER, List.of("account"))).hasErrors()).isTrue();
    }

    @Test
    void rejectsTokenFromAnotherIssuer() {
        assertThat(validator.validate(token("http://evil/realms/x", List.of("reservation-backend"))).hasErrors())
                .isTrue();
    }

    private static Jwt token(String issuer, List<String> audience) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("t").header("alg", "RS256")
                .subject("kc-1")
                .claim("iss", issuer)
                .audience(audience)
                .issuedAt(now.minus(1, ChronoUnit.MINUTES))
                .expiresAt(now.plus(5, ChronoUnit.MINUTES))
                .build();
    }
}
