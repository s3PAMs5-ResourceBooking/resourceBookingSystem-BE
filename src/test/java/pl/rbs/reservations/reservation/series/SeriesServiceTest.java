package pl.rbs.reservations.reservation.series;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.application.ReservationPersister;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.domain.ReservationEvents.SlotReleased;
import pl.rbs.reservations.reservation.domain.ReservationSeries;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.reservation.infrastructure.ReservationRepository;
import pl.rbs.reservations.reservation.infrastructure.ReservationSeriesRepository;
import pl.rbs.reservations.reservation.rules.ReservationPolicyValidator;
import pl.rbs.reservations.reservation.rules.ReservationRules;
import pl.rbs.reservations.reservation.series.SeriesService.SeriesCommand;
import pl.rbs.reservations.reservation.series.SeriesService.SeriesOccurrence;
import pl.rbs.reservations.reservation.series.SeriesService.SeriesResult;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.testsupport.Fixtures;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pl.rbs.reservations.testsupport.Fixtures.WARSAW;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class SeriesServiceTest {

    private final ReservationRepository reservations = mock(ReservationRepository.class);
    private final ReservationSeriesRepository seriesRepository = mock(ReservationSeriesRepository.class);
    private final ResourceRepository resources = mock(ResourceRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final SeriesService service = new SeriesService(new RecurrenceExpander(), reservations, seriesRepository,
            resources, users, new ReservationPolicyValidator(List.of(new ReservationRules.NotInPastRule(),
            new ReservationRules.GroupAccessRule())), new ReservationPersister(reservations), events,
            Fixtures.properties(), Fixtures.clock());

    private final CurrentUser lecturer = Fixtures.user("/pracownicy");
    private final Resource lab = Fixtures.room("Laboratorium 3");
    /** Poniedziałek 7.12.2026, 10:00. */
    private final OffsetDateTime firstStart = warsaw("2026-12-07T10:00").atZone(WARSAW).toOffsetDateTime();
    private final SeriesCommand weekly = new SeriesCommand(lab.getId(), firstStart, 90,
            "FREQ=WEEKLY;BYDAY=MO;COUNT=4", "Laboratorium");

    @BeforeEach
    void setUp() {
        when(resources.findById(lab.getId())).thenReturn(Optional.of(lab));
        when(resources.findForReservation(lab.getId())).thenReturn(Optional.of(lab));
        when(users.getReferenceById(lecturer.id())).thenReturn(Fixtures.appUser(lecturer));
        when(seriesRepository.save(any())).thenAnswer(inv -> Fixtures.withId(inv.getArgument(0)));
        when(reservations.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void previewMarksConflictingOccurrences() {
        Reservation existing = new Reservation(lab, Fixtures.appUser(Fixtures.user()),
                new TimeRange(warsaw("2026-12-14T09:00"), warsaw("2026-12-14T10:30")), "Inne", ReservationStatus.APPROVED);
        when(reservations.findOverlapping(eq(lab.getId()), any(), any(), any())).thenReturn(List.of(existing));

        List<SeriesOccurrence> preview = service.preview(lecturer, weekly);

        assertThat(preview).extracting(SeriesOccurrence::status).containsExactly(
                SeriesOccurrence.Status.AVAILABLE, SeriesOccurrence.Status.CONFLICT,
                SeriesOccurrence.Status.AVAILABLE, SeriesOccurrence.Status.AVAILABLE);
        assertThat(preview.get(1).index()).isEqualTo(2);
    }

    @Test
    void previewReportsPolicyViolations() {
        lab.replaceAllowedGroups(java.util.Set.of("/kadra"));

        List<SeriesOccurrence> preview = service.preview(lecturer, weekly);

        assertThat(preview).allSatisfy(o -> {
            assertThat(o.status()).isEqualTo(SeriesOccurrence.Status.POLICY_VIOLATION);
            assertThat(o.violations()).containsExactly("GROUP_ACCESS_DENIED");
        });
    }

    @Test
    void createIsAllOrNothing() {
        Reservation existing = new Reservation(lab, Fixtures.appUser(Fixtures.user()),
                new TimeRange(warsaw("2026-12-21T10:00"), warsaw("2026-12-21T11:00")), "Inne", ReservationStatus.PENDING);
        when(reservations.findOverlapping(eq(lab.getId()), any(), any(), any())).thenReturn(List.of(existing));

        assertThatThrownBy(() -> service.create(lecturer, weekly))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getCode()).isEqualTo("SERIES_CONFLICT");
                    assertThat((List<?>) api.getProperties().get("occurrences")).hasSize(1);
                });
        verify(seriesRepository, never()).save(any());
        verify(reservations, never()).saveAndFlush(any());
    }

    @Test
    void createSavesEveryOccurrenceLinkedToSeries() {
        SeriesResult result = service.create(lecturer, weekly);

        assertThat(result.reservations()).hasSize(4)
                .allSatisfy(r -> {
                    assertThat(r.getSeries()).isSameAs(result.series());
                    assertThat(r.getStatus()).isEqualTo(ReservationStatus.APPROVED);
                });
        assertThat(result.series().getTimeZone()).isEqualTo("Europe/Warsaw");
        verify(reservations, times(4)).saveAndFlush(any());
        verify(events).publishEvent(any(SeriesService.SeriesCreated.class));
    }

    @Test
    void seriesOnResourceRequiringApprovalIsPending() {
        lab.setRequiresApproval(true);

        assertThat(service.create(lecturer, weekly).reservations())
                .allSatisfy(r -> assertThat(r.getStatus()).isEqualTo(ReservationStatus.PENDING));
    }

    @Test
    void cancelAffectsOnlyFutureActiveOccurrences() {
        ReservationSeries series = Fixtures.withId(new ReservationSeries(Fixtures.appUser(lecturer), lab,
                "FREQ=WEEKLY;COUNT=2", Instant.now(), 60, "Europe/Warsaw", "Lab"));
        Reservation future = Fixtures.withId(new Reservation(lab, Fixtures.appUser(lecturer),
                new TimeRange(warsaw("2026-12-07T10:00"), warsaw("2026-12-07T11:00")), "Lab", ReservationStatus.APPROVED));
        when(seriesRepository.findById(series.getId())).thenReturn(Optional.of(series));
        when(reservations.findBySeriesIdAndStatusInAndEndAtAfter(eq(series.getId()), any(), any()))
                .thenReturn(List.of(future));

        service.cancel(lecturer, series.getId());

        assertThat(future.getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        assertThat(series.getCancelledAt()).isEqualTo(Fixtures.NOW);
        verify(events).publishEvent(new SlotReleased(lab.getId(), future.range()));
    }

    @Test
    void foreignSeriesIsHidden() {
        ReservationSeries series = Fixtures.withId(new ReservationSeries(Fixtures.appUser(lecturer), lab,
                "FREQ=WEEKLY;COUNT=2", Instant.now(), 60, "Europe/Warsaw", "Lab"));
        when(seriesRepository.findById(series.getId())).thenReturn(Optional.of(series));

        assertThatThrownBy(() -> service.get(Fixtures.user(), series.getId()))
                .extracting("code").isEqualTo("SERIES_NOT_FOUND");
    }
}
