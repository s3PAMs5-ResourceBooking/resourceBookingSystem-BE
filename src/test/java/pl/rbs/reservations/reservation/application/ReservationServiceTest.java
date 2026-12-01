package pl.rbs.reservations.reservation.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import pl.rbs.reservations.audit.AuditService;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.application.ReservationService.CreateReservationCommand;
import pl.rbs.reservations.reservation.application.ReservationService.RescheduleCommand;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCancelled;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationCreated;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationDecided;
import pl.rbs.reservations.reservation.domain.ReservationEvents.SlotReleased;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.reservation.infrastructure.ReservationRepository;
import pl.rbs.reservations.reservation.rules.ReservationPolicyValidator;
import pl.rbs.reservations.reservation.rules.ReservationRules;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.testsupport.Fixtures;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class ReservationServiceTest {

    private final ReservationRepository repository = mock(ReservationRepository.class);
    private final ResourceRepository resourceRepository = mock(ResourceRepository.class);
    private final AppUserRepository userRepository = mock(AppUserRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final AuditService audit = mock(AuditService.class);
    private final ReservationPersister persister = new ReservationPersister(repository);
    private final ReservationPolicyValidator validator = new ReservationPolicyValidator(List.of(
            new ReservationRules.ResourceActiveRule(), new ReservationRules.NotInPastRule(),
            new ReservationRules.MinAdvanceRule(), new ReservationRules.MaxDurationRule(),
            new ReservationRules.AvailabilityWindowRule(), new ReservationRules.GroupAccessRule()));
    private final ReservationService service = new ReservationService(repository, resourceRepository, userRepository,
            validator, persister, events, Fixtures.properties(), Fixtures.clock(), audit);

    private final CurrentUser user = Fixtures.user("/studenci");
    private final CurrentUser admin = Fixtures.admin();
    private final Resource room = Fixtures.room("Sala A-244");
    private final Instant start = warsaw("2026-12-07T10:00");
    private final Instant end = warsaw("2026-12-07T12:00");

    @BeforeEach
    void setUp() {
        when(resourceRepository.findForReservation(room.getId())).thenReturn(Optional.of(room));
        when(userRepository.getReferenceById(user.id())).thenReturn(Fixtures.appUser(user));
        when(userRepository.getReferenceById(admin.id())).thenReturn(Fixtures.appUser(admin));
        when(repository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void freeSlotIsApprovedImmediately() {
        Reservation reservation = service.create(user, command());

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.APPROVED);
        assertThat(reservation.range()).isEqualTo(new TimeRange(start, end));
        verify(events).publishEvent(any(ReservationCreated.class));
    }

    @Test
    void resourceRequiringApprovalCreatesPendingRequest() {
        room.setRequiresApproval(true);

        assertThat(service.create(user, command()).getStatus()).isEqualTo(ReservationStatus.PENDING);
    }

    @Test
    void adminReservationSkipsApproval() {
        room.setRequiresApproval(true);

        assertThat(service.create(admin, command()).getStatus()).isEqualTo(ReservationStatus.APPROVED);
    }

    @Test
    void occupiedSlotIsConflictWithWaitlistHint() {
        when(repository.existsOverlapping(room.getId(), start, end)).thenReturn(true);

        assertThatThrownBy(() -> service.create(user, command()))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getCode()).isEqualTo("RESERVATION_CONFLICT");
                    assertThat(api.getStatus().value()).isEqualTo(409);
                });
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void policyViolationStopsReservationBeforeDatabase() {
        room.setMaxDurationMin(60);

        assertThatThrownBy(() -> service.create(user, command())).extracting("code").isEqualTo("MAX_DURATION_EXCEEDED");
        verify(repository, never()).existsOverlapping(any(), any(), any());
    }

    @Test
    void unknownResourceIsNotFound() {
        CreateReservationCommand unknown = new CreateReservationCommand(UUID.randomUUID(), start, end, "x");

        assertThatThrownBy(() -> service.create(user, unknown)).extracting("code").isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void ownerCancelsAndSlotIsReleased() {
        Reservation reservation = existing(ReservationStatus.APPROVED, user);

        Reservation cancelled = service.cancel(user, reservation.getId());

        assertThat(cancelled.getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(events, atLeastOnce()).publishEvent(captor.capture());
        assertThat(captor.getAllValues()).anySatisfy(event -> {
            assertThat(event).isInstanceOf(ReservationCancelled.class);
            assertThat(((ReservationCancelled) event).byAdmin()).isFalse();
        });
        assertThat(captor.getAllValues()).contains(new SlotReleased(room.getId(), new TimeRange(start, end)));
    }

    @Test
    void adminCancellationIsMarkedAsByAdmin() {
        Reservation reservation = existing(ReservationStatus.APPROVED, user);

        service.cancel(admin, reservation.getId());

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(events, atLeastOnce()).publishEvent(captor.capture());
        assertThat(captor.getAllValues()).anySatisfy(event ->
                assertThat(event).isInstanceOfSatisfying(ReservationCancelled.class, c -> assertThat(c.byAdmin()).isTrue()));
    }

    @Test
    void otherUserCannotCancel() {
        Reservation reservation = existing(ReservationStatus.APPROVED, user);

        assertThatThrownBy(() -> service.cancel(Fixtures.user(), reservation.getId()))
                .extracting("code").isEqualTo("NOT_RESERVATION_OWNER");
    }

    @Test
    void otherUsersReservationIsHiddenOnRead() {
        Reservation reservation = existing(ReservationStatus.APPROVED, user);

        assertThatThrownBy(() -> service.get(Fixtures.user(), reservation.getId()))
                .extracting("code").isEqualTo("RESERVATION_NOT_FOUND");
        assertThat(service.get(admin, reservation.getId())).isSameAs(reservation);
    }

    @Test
    void adminApprovesPendingRequest() {
        Reservation reservation = existing(ReservationStatus.PENDING, user);

        assertThat(service.approve(admin, reservation.getId()).getStatus()).isEqualTo(ReservationStatus.APPROVED);
        verify(events).publishEvent(any(ReservationDecided.class));
    }

    @Test
    void rejectionRequiresReasonAndReleasesSlot() {
        Reservation reservation = existing(ReservationStatus.PENDING, user);

        assertThatThrownBy(() -> service.reject(admin, reservation.getId(), "  "))
                .extracting("code").isEqualTo("REJECT_REASON_REQUIRED");

        Reservation rejected = service.reject(admin, reservation.getId(), " Awaria sprzętu ");

        assertThat(rejected.getStatus()).isEqualTo(ReservationStatus.REJECTED);
        assertThat(rejected.getRejectReason()).isEqualTo("Awaria sprzętu");
        verify(events).publishEvent(new SlotReleased(room.getId(), new TimeRange(start, end)));
    }

    @Test
    void expiredPendingRequestsAreRejectedAutomatically() {
        Reservation stale = existing(ReservationStatus.PENDING, user);
        when(repository.findByStatusAndStartAtLessThanEqual(eq(ReservationStatus.PENDING), any()))
                .thenReturn(List.of(stale));

        assertThat(service.rejectExpiredPending()).isEqualTo(1);
        assertThat(stale.getStatus()).isEqualTo(ReservationStatus.REJECTED);
        assertThat(stale.getDecidedBy()).isNull();
        assertThat(stale.getRejectReason()).isEqualTo(ReservationService.AUTO_REJECT_REASON);
    }

    @Test
    void rescheduleChecksConflictsExcludingItself() {
        Reservation reservation = existing(ReservationStatus.APPROVED, user);
        Instant newStart = warsaw("2026-12-08T10:00");
        Instant newEnd = warsaw("2026-12-08T11:00");
        when(repository.existsOverlappingExcept(room.getId(), newStart, newEnd, reservation.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.reschedule(user, reservation.getId(),
                new RescheduleCommand(newStart, newEnd, "x", null)))
                .extracting("code").isEqualTo("RESERVATION_CONFLICT");
    }

    @Test
    void rescheduleReleasesPreviousSlot() {
        Reservation reservation = existing(ReservationStatus.APPROVED, user);
        Instant newStart = warsaw("2026-12-08T10:00");
        Instant newEnd = warsaw("2026-12-08T11:00");

        service.reschedule(user, reservation.getId(), new RescheduleCommand(newStart, newEnd, "x", 0));

        assertThat(reservation.range()).isEqualTo(new TimeRange(newStart, newEnd));
        verify(events).publishEvent(new SlotReleased(room.getId(), new TimeRange(start, end)));
    }

    @Test
    void rescheduleWithStaleVersionIsRejected() {
        Reservation reservation = existing(ReservationStatus.APPROVED, user);

        assertThatThrownBy(() -> service.reschedule(user, reservation.getId(),
                new RescheduleCommand(start, end, "x", 5)))
                .extracting("code").isEqualTo("CONCURRENT_MODIFICATION");
    }

    @Test
    void queryRangeIsLimited() {
        TimeRange tooLong = new TimeRange(warsaw("2026-01-01T00:00"), warsaw("2028-01-01T00:00"));

        assertThatThrownBy(() -> service.listForUser(user.id(), tooLong, ReservationStatus.ACTIVE))
                .extracting("code").isEqualTo("INVALID_TIME_RANGE");
    }

    private CreateReservationCommand command() {
        return new CreateReservationCommand(room.getId(), start, end, "Zajęcia");
    }

    private Reservation existing(ReservationStatus status, CurrentUser owner) {
        Reservation reservation = Fixtures.withId(new Reservation(room, Fixtures.appUser(owner),
                new TimeRange(start, end), "Zajęcia", status));
        when(repository.findById(reservation.getId())).thenReturn(Optional.of(reservation));
        return reservation;
    }
}
