package pl.rbs.reservations;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.GlobalExceptionHandler;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.application.ReservationService;
import pl.rbs.reservations.reservation.application.ReservationService.CreateReservationCommand;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.reservation.series.SeriesService;
import pl.rbs.reservations.reservation.series.SeriesService.SeriesCommand;
import pl.rbs.reservations.resource.application.AttributeFilter;
import pl.rbs.reservations.resource.application.ResourceCommand;
import pl.rbs.reservations.resource.application.ResourceSearchCriteria;
import pl.rbs.reservations.resource.application.ResourceService;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resourcetype.application.ResourceTypeService;
import pl.rbs.reservations.resourcetype.application.ResourceTypeService.ResourceTypeCommand;
import pl.rbs.reservations.resourcetype.domain.AttributeDefinition;
import pl.rbs.reservations.resourcetype.domain.AttributeType;
import pl.rbs.reservations.resourcetype.domain.ResourceType;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.stats.StatsRepository;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;
import pl.rbs.reservations.waitlist.application.WaitlistService;
import pl.rbs.reservations.waitlist.domain.WaitlistEntry;
import pl.rbs.reservations.waitlist.domain.WaitlistStatus;
import pl.rbs.reservations.waitlist.infrastructure.WaitlistRepository;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Testy na prawdziwym PostgreSQL 16 (Testcontainers): migracje Flyway + {@code ddl-auto=validate},
 * więzy EXCLUDE, wyścig 20 równoległych rezerwacji (US-06), zapytania natywne i JSONB.
 * Bez działającego Dockera klasa jest pomijana.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "app.mail.enabled=false",
        "app.keycloak.admin.enabled=false",
        "app.jobs.interval-ms=3600000"
})
class DatabaseIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    ResourceTypeService typeService;
    @Autowired
    ResourceService resourceService;
    @Autowired
    ReservationService reservationService;
    @Autowired
    SeriesService seriesService;
    @Autowired
    WaitlistService waitlistService;
    @Autowired
    WaitlistRepository waitlistRepository;
    @Autowired
    StatsRepository statsRepository;
    @Autowired
    AppUserRepository userRepository;
    @Autowired
    JdbcClient jdbc;

    private Resource room;
    private CurrentUser alice;
    private CurrentUser bob;
    /** Jutro + 2 dni, pełna godzina (z zapasem na reguły wyprzedzenia). */
    private Instant base;

    @BeforeEach
    void setUp() {
        ResourceType type = typeService.create(new ResourceTypeCommand("ROOM_" + shortId(), "Sala", null, List.of(
                AttributeDefinition.of("seats", AttributeType.INTEGER, true),
                AttributeDefinition.of("projector", AttributeType.BOOLEAN, false))));
        room = resourceService.create(new ResourceCommand(type.getId(), "Sala " + shortId(), null, "Budynek A",
                Map.of("seats", 30, "projector", true), false, false, null, null, List.of(), Set.of(), null));
        alice = user("alice");
        bob = user("bob");
        base = Instant.now().plus(Duration.ofDays(3)).truncatedTo(ChronoUnit.HOURS);
    }

    @Test
    void twentyConcurrentRequestsForSameSlotProduceExactlyOneReservation() throws Exception {
        int threads = 20;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<String>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            CurrentUser user = i % 2 == 0 ? alice : bob;
            results.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    reservationService.create(user, command(base, base.plus(Duration.ofHours(2))));
                    return "CREATED";
                } catch (ApiException ex) {
                    return ex.getCode();
                }
            }));
        }
        ready.await(10, TimeUnit.SECONDS);
        start.countDown();
        List<String> outcomes = new ArrayList<>();
        for (Future<String> result : results) {
            outcomes.add(result.get(60, TimeUnit.SECONDS));
        }
        pool.shutdown();

        assertThat(outcomes).filteredOn("CREATED"::equals).hasSize(1);
        assertThat(outcomes).filteredOn("RESERVATION_CONFLICT"::equals).hasSize(threads - 1);
        assertThat(activeReservations()).isEqualTo(1);
    }

    @Test
    void exclusionConstraintRejectsOverlapWrittenDirectlyToDatabase() {
        Reservation first = reservationService.create(alice, command(base, base.plus(Duration.ofHours(2))));

        assertThatThrownBy(() -> jdbc.sql("""
                        INSERT INTO reservation (id, resource_id, user_id, start_at, end_at, title, status)
                        VALUES (:id, :resource, :user, :start, :end, 'x', 'APPROVED')""")
                .param("id", UUID.randomUUID())
                .param("resource", room.getId())
                .param("user", bob.id())
                .param("start", first.getStartAt().plus(Duration.ofHours(1)).atOffset(ZoneOffset.UTC))
                .param("end", first.getEndAt().plus(Duration.ofHours(1)).atOffset(ZoneOffset.UTC))
                .update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(GlobalExceptionHandler.isExclusionViolation(ex)).isTrue());
    }

    @Test
    void adjacentReservationsDoNotCollideAndCancellationFreesSlot() {
        Reservation morning = reservationService.create(alice, command(base, base.plus(Duration.ofHours(1))));
        reservationService.create(bob, command(base.plus(Duration.ofHours(1)), base.plus(Duration.ofHours(2))));

        reservationService.cancel(alice, morning.getId());
        Reservation again = reservationService.create(bob, command(base, base.plus(Duration.ofHours(1))));

        assertThat(again.getStatus()).isEqualTo(ReservationStatus.APPROVED);
        assertThat(activeReservations()).isEqualTo(2);
    }

    @Test
    void attributeFiltersRunAgainstJsonb() {
        List<AttributeFilter> filters = AttributeFilter.fromParams(Map.of(
                "attr.seats.gte", "20", "attr.projector", "true"));
        ResourceSearchCriteria criteria = new ResourceSearchCriteria(room.getType().getId(), null, null, filters,
                new TimeRange(base, base.plus(Duration.ofHours(1))), false);

        assertThat(resourceService.search(criteria, 0, 20).getContent()).extracting(Resource::getId)
                .containsExactly(room.getId());

        reservationService.create(alice, command(base, base.plus(Duration.ofHours(1))));
        assertThat(resourceService.search(criteria, 0, 20).getContent()).isEmpty();

        List<AttributeFilter> tooBig = AttributeFilter.fromParams(Map.of("attr.seats.gte", "100"));
        assertThat(resourceService.search(new ResourceSearchCriteria(room.getType().getId(), null, null, tooBig,
                null, false), 0, 20).getContent()).isEmpty();
    }

    @Test
    void seriesIsCreatedAtomically() {
        Reservation blocker = reservationService.create(bob, command(base.plus(Duration.ofDays(14)),
                base.plus(Duration.ofDays(14)).plus(Duration.ofHours(1))));
        SeriesCommand weekly = new SeriesCommand(room.getId(), base.atOffset(ZoneOffset.UTC), 60,
                "FREQ=WEEKLY;COUNT=4", "Seria");

        assertThatThrownBy(() -> seriesService.create(alice, weekly)).extracting("code").isEqualTo("SERIES_CONFLICT");
        assertThat(activeReservations()).isEqualTo(1);

        reservationService.cancel(bob, blocker.getId());
        assertThat(seriesService.create(alice, weekly).reservations()).hasSize(4);
        assertThat(activeReservations()).isEqualTo(4);
    }

    @Test
    void releasedSlotIsOfferedToFirstWaitingUser() {
        Reservation taken = reservationService.create(alice, command(base, base.plus(Duration.ofHours(1))));
        WaitlistEntry entry = waitlistService.join(bob, room.getId(), taken.range());

        jdbc.sql("UPDATE reservation SET status = 'CANCELLED' WHERE id = :id").param("id", taken.getId()).update();
        int offered = waitlistService.processRelease(room.getId(), taken.range());

        assertThat(offered).isEqualTo(1);
        WaitlistEntry reloaded = waitlistRepository.findById(entry.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(WaitlistStatus.NOTIFIED);
        // okno wyłączności: inna osoba nie zarezerwuje tego terminu
        assertThatThrownBy(() -> reservationService.create(alice, command(base, base.plus(Duration.ofHours(1)))))
                .extracting("code").isEqualTo("SLOT_HELD_FOR_WAITLIST");
        Reservation bobs = reservationService.create(bob, command(base, base.plus(Duration.ofHours(1))));
        assertThat(waitlistRepository.findById(entry.getId()).orElseThrow().getFulfilledReservationId())
                .isEqualTo(bobs.getId());
    }

    @Test
    void statisticsQueriesExecute() {
        reservationService.create(alice, command(base, base.plus(Duration.ofHours(2))));
        TimeRange range = new TimeRange(base.minus(Duration.ofDays(1)), base.plus(Duration.ofDays(1)));

        assertThat(statsRepository.reservedMinutes(range, room.getId())).containsEntry(room.getId(), 120L);
        assertThat(statsRepository.heatmap(range, java.time.ZoneId.of("Europe/Warsaw"), room.getId())).hasSize(1);
        assertThat(statsRepository.countByStatus(range)).containsKey("APPROVED");
    }

    @Test
    void deactivatingResourceCancelsFutureReservationsAndWaitlist() {
        Reservation future = reservationService.create(alice, command(base, base.plus(Duration.ofHours(1))));
        WaitlistEntry waiting = waitlistService.join(bob, room.getId(), future.range());

        resourceService.deactivate(room.getId(), alice.id());

        assertThat(activeReservations()).isZero();
        assertThat(waitlistRepository.findById(waiting.getId()).orElseThrow().getStatus())
                .isEqualTo(WaitlistStatus.CANCELLED);
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE action = 'RESERVATION_CANCELLED_RESOURCE_DEACTIVATED'"
                + " AND entity_id = :id").param("id", future.getId()).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void missedCheckInIsMarkedNoShowInDatabase() {
        jdbc.sql("UPDATE resource SET check_in_required = TRUE WHERE id = :id").param("id", room.getId()).update();
        Reservation started = reservationService.create(alice, command(base, base.plus(Duration.ofHours(2))));
        // przesuwamy w przeszłość z pominięciem reguł: rezerwacja trwa od 30 min bez check-in
        Instant now = Instant.now();
        jdbc.sql("UPDATE reservation SET start_at = :s, end_at = :e WHERE id = :id")
                .param("s", now.minus(Duration.ofMinutes(30)).atOffset(ZoneOffset.UTC))
                .param("e", now.plus(Duration.ofMinutes(90)).atOffset(ZoneOffset.UTC))
                .param("id", started.getId()).update();

        assertThat(reservationService.markNoShows()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.sql("SELECT status FROM reservation WHERE id = :id").param("id", started.getId())
                .query(String.class).single()).isEqualTo("NO_SHOW");
        assertThat(activeReservations()).isZero(); // termin zwolniony (EXCLUDE obejmuje tylko PENDING/APPROVED)
    }

    @Test
    void activeAdminsAreFoundByLocalFlag() {
        AppUser admin = userRepository.save(new AppUser("kc-admin-" + shortId(), "admin@test.local"));
        admin.setAdmin(true);
        userRepository.save(admin);
        AppUser blockedAdmin = new AppUser("kc-blocked-" + shortId(), "old-admin@test.local");
        blockedAdmin.setAdmin(true);
        blockedAdmin.setBlocked(true);
        userRepository.save(blockedAdmin);

        assertThat(userRepository.findByAdminTrueAndBlockedFalse()).extracting(AppUser::getKeycloakId)
                .contains(admin.getKeycloakId())
                .doesNotContain(blockedAdmin.getKeycloakId(), alice.keycloakId());
    }

    private CreateReservationCommand command(Instant start, Instant end) {
        return new CreateReservationCommand(room.getId(), start, end, "Spotkanie");
    }

    private long activeReservations() {
        return jdbc.sql("SELECT count(*) FROM reservation WHERE resource_id = :id AND status IN ('PENDING','APPROVED')")
                .param("id", room.getId()).query(Long.class).single();
    }

    private CurrentUser user(String name) {
        AppUser user = userRepository.save(new AppUser("kc-" + name + "-" + shortId(), name + "@test.local"));
        return new CurrentUser(user.getId(), user.getKeycloakId(), user.getEmail(), null, null, Set.of("USER"),
                Set.of());
    }

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }
}
