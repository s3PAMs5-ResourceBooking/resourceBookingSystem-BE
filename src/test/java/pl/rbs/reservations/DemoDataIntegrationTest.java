package pl.rbs.reservations;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.application.ReservationService;
import pl.rbs.reservations.reservation.application.ReservationService.CreateReservationCommand;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.resource.application.AttributeFilter;
import pl.rbs.reservations.resource.application.ResourceSearchCriteria;
import pl.rbs.reservations.resource.application.ResourceService;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resourcetype.application.ResourceTypeService;
import pl.rbs.reservations.resourcetype.domain.ResourceType;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.security.JwtUserInfo;
import pl.rbs.reservations.user.application.UserProvisioningService;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Profil "demo": skrypt {@code db/demo/R__demo_data.sql} wykonuje się po
 * migracjach,
 * nie narusza więzów (w tym EXCLUDE) i daje dane spójne z logiką aplikacji.
 */
@Testcontainers(disabledWithoutDocker = true)
@ActiveProfiles("demo")
@SpringBootTest(properties = {
                "app.mail.enabled=false",
                "app.keycloak.admin.enabled=false",
                "app.jobs.interval-ms=3600000"
})
class DemoDataIntegrationTest {

        static final UUID JAN = UUID.fromString("a0000000-0000-4000-8000-000000000002");
        static final UUID AULA = UUID.fromString("c0000000-0000-4000-8000-000000000002");
        static final UUID SALA_A101 = UUID.fromString("c0000000-0000-4000-8000-000000000001");

        @Container
        @ServiceConnection
        static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

        @Autowired
        JdbcClient jdbc;
        @Autowired
        ResourceTypeService typeService;
        @Autowired
        ResourceService resourceService;
        @Autowired
        ReservationService reservationService;
        @Autowired
        AppUserRepository userRepository;
        @Autowired
        UserProvisioningService provisioningService;

        @Test
        void demoDataIsLoaded() {
                assertThat(count("resource_type")).isEqualTo(5);
                assertThat(count("resource")).isEqualTo(27);
                assertThat(count("resource_photo")).isEqualTo(27);
                assertThat(jdbc.sql("SELECT COUNT(DISTINCT resource_id) FROM resource_photo")
                                .query(Long.class).single()).isEqualTo(27);
                assertThat(count("reservation")).isEqualTo(17); // 13 pojedynczych + 4 wystąpienia serii
                assertThat(count("waitlist_entry")).isEqualTo(1);
                assertThat(count("notification")).isEqualTo(4);
                assertThat(userRepository.findByAdminTrueAndBlockedFalse()).extracting(AppUser::getEmail)
                                .containsExactly("admin@test.local");
                assertThat(jdbc.sql("SELECT count(*) FROM reservation WHERE status = 'NO_SHOW'").query(Long.class)
                                .single())
                                .isEqualTo(1);
                // historyczne rezerwacje są już rozstrzygnięte — zadanie no-show nie ma nic do
                // zrobienia
                assertThat(reservationService.markNoShows()).isZero();
        }

        @Test
        void attributeSchemasAndValuesAreReadableByJpa() {
                List<ResourceType> types = typeService.list();
                assertThat(types).extracting(ResourceType::getCode).containsExactlyInAnyOrder("ROOM", "CAR", "LAPTOP",
                                "AV", "ELECTRONICS");
                assertThat(types).allSatisfy(t -> assertThat(t.getAttributeSchema()).isNotEmpty());

                Resource lab = resourceService.get(UUID.fromString("c0000000-0000-4000-8000-000000000003"), false);
                assertThat(lab.getAllowedGroups()).containsExactly("/pracownicy");
                assertThat(lab.getAvailabilityWindows()).hasSize(5);
                assertThat(lab.getAttributes()).containsEntry("projector", true);
        }

        @Test
        void searchFindsRoomsByAttributesAndHidesInactiveOne() {
                List<Resource> bigRooms = resourceService.search(new ResourceSearchCriteria(null, null, null,
                                AttributeFilter.fromParams(Map.of("attr.seats.gte", "20", "attr.projector", "true")),
                                null, false),
                                0, 20).getContent();

                assertThat(bigRooms).extracting(Resource::getName)
                                .containsExactlyInAnyOrder(
                                                "Aula A-244",
                                                "Laboratorium B-12",
                                                "Sala A-101",
                                                "Sala konferencyjna A-205",
                                                "Sala konferencyjna D-301");
        }

        @Test
        void manuallyCreatedKeycloakAccountTakesOverSeededAccount() {
                String randomSub = UUID.randomUUID().toString();

                AppUser jan = provisioningService
                                .provision(new JwtUserInfo(randomSub, "user@test.local", "Jan", "Testowy",
                                                Set.of("USER"), Set.of("/studenci"), true));

                assertThat(jan.getId()).isEqualTo(JAN);
                assertThat(jan.getKeycloakId()).isEqualTo(randomSub);
                assertThat(jan.getIcalToken()).isEqualTo("demo-user-calendar-token");
                // kolejne logowanie trafia już po identyfikatorze z Keycloak
                assertThat(provisioningService.provision(new JwtUserInfo(randomSub, "user@test.local", "Jan", "Testowy",
                                Set.of("USER"), Set.of("/studenci"), true)).getId()).isEqualTo(JAN);
        }

        @Test
        void seededAdminIsAnAdministratorBeforeFirstLogin() {
                assertThat(userRepository.findById(UUID.fromString("a0000000-0000-4000-8000-000000000001")))
                                .get()
                                .satisfies(admin -> {
                                        assertThat(admin.isAdmin()).isTrue();
                                        assertThat(admin.isSeeded()).isTrue();
                                });
        }

        @Test
        void seededReservationsBlockTheirSlots() {
                Reservation pending = reservationService.get(jan(),
                                UUID.fromString("f0000000-0000-4000-8000-000000000003"));
                assertThat(pending.getStatus()).isEqualTo(ReservationStatus.PENDING);

                Reservation konsultacje = reservationService.get(jan(),
                                UUID.fromString("f0000000-0000-4000-8000-000000000001"));
                assertThatThrownBy(() -> reservationService.create(jan(), new CreateReservationCommand(SALA_A101,
                                konsultacje.getStartAt(), konsultacje.getEndAt(), "Duplikat")))
                                .extracting("code").isEqualTo("RESERVATION_CONFLICT");

                TimeRange wide = new TimeRange(konsultacje.getStartAt().minusSeconds(30L * 24 * 3600),
                                konsultacje.getStartAt().plusSeconds(30L * 24 * 3600));
                assertThat(reservationService.listForUser(JAN, wide, EnumSet.allOf(ReservationStatus.class)))
                                .extracting(r -> r.getResource().getId())
                                .contains(SALA_A101, AULA);
        }

        private CurrentUser jan() {
                return new CurrentUser(JAN, "seed:user@test.local", "user@test.local", "Jan", "Testowy",
                                Set.of("USER"), Set.of("/studenci"));
        }

        private long count(String table) {
                return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
        }
}
