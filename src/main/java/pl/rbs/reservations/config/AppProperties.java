package pl.rbs.reservations.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.time.ZoneId;

/**
 * Konfiguracja aplikacji (prefiks {@code app}).
 */
@ConfigurationProperties("app")
public record AppProperties(
        @DefaultValue("Europe/Warsaw") ZoneId timeZone,
        @DefaultValue("http://localhost:5173") String frontendUrl,
        @DefaultValue("http://localhost:8080") String publicApiUrl,
        @DefaultValue Keycloak keycloak,
        @DefaultValue Reservation reservation,
        @DefaultValue Waitlist waitlist,
        @DefaultValue Mail mail,
        @DefaultValue Storage storage) {

    public record Keycloak(
            @DefaultValue("http://localhost:8180/realms/reservations") String issuerUri,
            String jwkSetUri,
            @DefaultValue("reservation-backend") String audience,
            @DefaultValue Admin admin) {
    }

    public record Admin(
            @DefaultValue("false") boolean enabled,
            @DefaultValue("http://localhost:8180") String serverUrl,
            @DefaultValue("reservations") String realm,
            @DefaultValue("reservation-backend") String clientId,
            String clientSecret) {
    }

    /**
     * @param checkInOpensMinutes ile minut przed rozpoczęciem można potwierdzić obecność
     * @param checkInGraceMinutes ile minut po rozpoczęciu czekamy na potwierdzenie, zanim uznamy NO_SHOW
     */
    public record Reservation(@DefaultValue("100") int maxSeriesOccurrences,
                              @DefaultValue("15") int checkInOpensMinutes,
                              @DefaultValue("15") int checkInGraceMinutes) {

        public Duration checkInOpens() {
            return Duration.ofMinutes(checkInOpensMinutes);
        }

        public Duration checkInGrace() {
            return Duration.ofMinutes(checkInGraceMinutes);
        }
    }

    public record Waitlist(@DefaultValue("30") int exclusivityMinutes) {
    }

    public record Mail(@DefaultValue("true") boolean enabled,
                       @DefaultValue("noreply@reservations.local") String from) {
    }

    public record Storage(@DefaultValue("uploads") String uploadDir) {
    }
}
