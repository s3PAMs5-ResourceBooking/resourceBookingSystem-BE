package pl.rbs.reservations.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;

/**
 * Budowanie tokenów JWT w testach jednostkowych.
 */
public final class TestJwts {

    private TestJwts() {
    }

    public static Jwt.Builder builder(String subject) {
        return Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject(subject)
                .issuedAt(Instant.parse("2026-12-01T10:00:00Z"))
                .expiresAt(Instant.parse("2026-12-01T10:05:00Z"));
    }
}
