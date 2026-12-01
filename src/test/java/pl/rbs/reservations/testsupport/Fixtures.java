package pl.rbs.reservations.testsupport;

import org.springframework.test.util.ReflectionTestUtils;
import pl.rbs.reservations.config.AppProperties;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resourcetype.domain.AttributeDefinition;
import pl.rbs.reservations.resourcetype.domain.AttributeType;
import pl.rbs.reservations.resourcetype.domain.ResourceType;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.user.domain.AppUser;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Wspólne obiekty testowe.
 */
public final class Fixtures {

    public static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");
    /** „Teraz” w testach: poniedziałek 30.11.2026, 10:00 czasu polskiego. */
    public static final Instant NOW = Instant.parse("2026-11-30T09:00:00Z");

    private Fixtures() {
    }

    public static Clock clock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    public static AppProperties properties() {
        return new AppProperties(WARSAW, "http://localhost:5173", "http://localhost:8080",
                new AppProperties.Keycloak("http://kc/realms/reservations", null, "reservation-backend",
                        new AppProperties.Admin(false, "http://kc", "reservations", "reservation-backend", "secret")),
                new AppProperties.Reservation(100, 15, 15),
                new AppProperties.Waitlist(30),
                new AppProperties.Mail(true, "noreply@reservations.local"),
                new AppProperties.Storage("uploads"));
    }

    public static ResourceType roomType() {
        ResourceType type = new ResourceType("ROOM", "Sala", null, List.of(
                AttributeDefinition.of("seats", AttributeType.INTEGER, true),
                AttributeDefinition.of("projector", AttributeType.BOOLEAN, false)));
        return withId(type);
    }

    public static Resource room(String name) {
        Resource resource = new Resource(roomType(), name);
        return withId(resource);
    }

    public static CurrentUser user(String... groups) {
        return new CurrentUser(UUID.randomUUID(), "kc-" + UUID.randomUUID(), "jan@test.local", "Jan", "Testowy",
                Set.of("USER"), Set.of(groups));
    }

    public static CurrentUser admin() {
        return new CurrentUser(UUID.randomUUID(), "kc-admin", "admin@test.local", "Anna", "Admin",
                Set.of("USER", "ADMIN"), Set.of("/pracownicy"));
    }

    public static AppUser appUser(CurrentUser user) {
        AppUser appUser = new AppUser(user.keycloakId(), user.email());
        appUser.setFirstName(user.firstName());
        appUser.setLastName(user.lastName());
        ReflectionTestUtils.setField(appUser, "id", user.id());
        return appUser;
    }

    public static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }

    /** Czas lokalny w Warszawie, np. {@code warsaw("2026-12-07T10:00")}. */
    public static Instant warsaw(String localDateTime) {
        return java.time.LocalDateTime.parse(localDateTime).atZone(WARSAW).toInstant();
    }
}
