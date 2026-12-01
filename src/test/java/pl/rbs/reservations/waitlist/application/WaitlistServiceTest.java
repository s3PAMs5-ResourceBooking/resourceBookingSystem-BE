package pl.rbs.reservations.waitlist.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import pl.rbs.reservations.audit.AuditService;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.domain.ReservationEvents.ReservationSnapshot;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.reservation.infrastructure.ReservationRepository;
import pl.rbs.reservations.reservation.rules.ReservationPolicyValidator;
import pl.rbs.reservations.reservation.rules.ReservationRules;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.testsupport.Fixtures;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;
import pl.rbs.reservations.waitlist.application.WaitlistService.WaitlistHoldReleased;
import pl.rbs.reservations.waitlist.domain.WaitlistEntry;
import pl.rbs.reservations.waitlist.domain.WaitlistStatus;
import pl.rbs.reservations.waitlist.infrastructure.WaitlistRepository;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pl.rbs.reservations.testsupport.Fixtures.NOW;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class WaitlistServiceTest {

    private final WaitlistRepository repository = mock(WaitlistRepository.class);
    private final ReservationRepository reservations = mock(ReservationRepository.class);
    private final ResourceRepository resources = mock(ResourceRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final AuditService audit = mock(AuditService.class);
    private final WaitlistService service = new WaitlistService(repository, reservations, resources, users,
            new ReservationPolicyValidator(List.of(new ReservationRules.NotInPastRule(),
                    new ReservationRules.GroupAccessRule(), new WaitlistExclusivityRule(repository))),
            events, Fixtures.properties(), Fixtures.clock(), audit);

    private final CurrentUser user = Fixtures.user("/studenci");
    private final Resource room = Fixtures.room("Sala A-244");
    private final TimeRange slot = new TimeRange(warsaw("2026-12-07T10:00"), warsaw("2026-12-07T12:00"));

    @BeforeEach
    void setUp() {
        when(resources.findById(room.getId())).thenReturn(Optional.of(room));
        when(users.getReferenceById(user.id())).thenReturn(Fixtures.appUser(user));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void joinsQueueForOccupiedSlot() {
        when(reservations.existsOverlapping(room.getId(), slot.start(), slot.end())).thenReturn(true);

        WaitlistEntry entry = service.join(user, room.getId(), slot);

        assertThat(entry.getStatus()).isEqualTo(WaitlistStatus.WAITING);
        assertThat(entry.range()).isEqualTo(slot);
    }

    @Test
    void joiningQueueForFreeSlotIsPointless() {
        assertThatThrownBy(() -> service.join(user, room.getId(), slot)).extracting("code").isEqualTo("SLOT_AVAILABLE");
    }

    @Test
    void slotHeldForSomeoneElseCanBeQueuedFor() {
        when(repository.existsHeldByOthers(eq(room.getId()), any(), any(), any(), eq(user.id()))).thenReturn(true);

        assertThat(service.join(user, room.getId(), slot).getStatus()).isEqualTo(WaitlistStatus.WAITING);
    }

    @Test
    void duplicateEntryIsRejected() {
        when(reservations.existsOverlapping(room.getId(), slot.start(), slot.end())).thenReturn(true);
        when(repository.existsActiveDuplicate(user.id(), room.getId(), slot.start(), slot.end())).thenReturn(true);

        assertThatThrownBy(() -> service.join(user, room.getId(), slot))
                .extracting("code").isEqualTo("ALREADY_ON_WAITLIST");
    }

    @Test
    void resourcePoliciesApplyToWaitlist() {
        room.replaceAllowedGroups(Set.of("/pracownicy"));
        when(reservations.existsOverlapping(room.getId(), slot.start(), slot.end())).thenReturn(true);

        assertThatThrownBy(() -> service.join(user, room.getId(), slot))
                .extracting("code").isEqualTo("GROUP_ACCESS_DENIED");
    }

    @Test
    void releaseOffersSlotToNextInLineAndStops() {
        WaitlistEntry first = waiting(slot);
        when(repository.lockNextCandidate(room.getId(), slot.start(), slot.end(), NOW))
                .thenReturn(Optional.of(first))
                .thenReturn(Optional.empty());

        int offered = service.processRelease(room.getId(), slot);

        assertThat(offered).isEqualTo(1);
        assertThat(first.getStatus()).isEqualTo(WaitlistStatus.NOTIFIED);
        assertThat(first.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
        ArgumentCaptor<WaitlistEvents.SlotOffered> captor = ArgumentCaptor.forClass(WaitlistEvents.SlotOffered.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue().userId()).isEqualTo(user.id());
        assertThat(captor.getValue().holdUntil()).isEqualTo(first.getExpiresAt());
    }

    @Test
    void releaseWithEmptyQueueDoesNothing() {
        when(repository.lockNextCandidate(any(), any(), any(), any())).thenReturn(Optional.empty());

        assertThat(service.processRelease(room.getId(), slot)).isZero();
        verify(events, never()).publishEvent(any());
    }

    @Test
    void expiredHoldsPassSlotFurther() {
        WaitlistEntry holding = waiting(slot);
        holding.offer(NOW.minus(Duration.ofHours(1)), Duration.ofMinutes(30));
        WaitlistEntry stale = waiting(slot);
        when(repository.findByStatusAndExpiresAtLessThanEqual(WaitlistStatus.NOTIFIED, NOW)).thenReturn(List.of(holding));
        when(repository.findByStatusAndStartAtLessThanEqual(WaitlistStatus.WAITING, NOW)).thenReturn(List.of(stale));

        List<WaitlistHoldReleased> released = service.expireHolds();

        assertThat(holding.getStatus()).isEqualTo(WaitlistStatus.EXPIRED);
        assertThat(stale.getStatus()).isEqualTo(WaitlistStatus.EXPIRED);
        assertThat(released).containsExactly(new WaitlistHoldReleased(room.getId(), slot));
    }

    @Test
    void leavingDuringHoldReleasesSlotForNextPerson() {
        WaitlistEntry entry = waiting(slot);
        entry.offer(NOW, Duration.ofMinutes(30));
        when(repository.findById(entry.getId())).thenReturn(Optional.of(entry));

        service.leave(user, entry.getId());

        assertThat(entry.getStatus()).isEqualTo(WaitlistStatus.CANCELLED);
        verify(events).publishEvent(new WaitlistHoldReleased(room.getId(), slot));
    }

    @Test
    void cannotLeaveSomeoneElsesEntry() {
        WaitlistEntry entry = waiting(slot);
        when(repository.findById(entry.getId())).thenReturn(Optional.of(entry));

        assertThatThrownBy(() -> service.leave(Fixtures.user(), entry.getId()))
                .extracting("code").isEqualTo("WAITLIST_ENTRY_NOT_FOUND");
    }

    @Test
    void reservationByWaitingUserFulfilsEntry() {
        WaitlistEntry entry = waiting(slot);
        entry.offer(NOW, Duration.ofMinutes(30));
        UUID reservationId = UUID.randomUUID();
        when(repository.findActiveForUser(user.id(), room.getId(), slot.start(), slot.end())).thenReturn(List.of(entry));

        service.fulfil(new ReservationSnapshot(reservationId, room.getId(), room.getName(), user.id(), "x", slot,
                ReservationStatus.APPROVED));

        assertThat(entry.getStatus()).isEqualTo(WaitlistStatus.FULFILLED);
        assertThat(entry.getFulfilledReservationId()).isEqualTo(reservationId);
    }

    @Test
    void positionCountsEarlierEntries() {
        WaitlistEntry entry = waiting(slot);
        ReflectionTestUtils.setField(entry, "createdAt", NOW);
        when(repository.countAhead(room.getId(), slot.start(), slot.end(), NOW)).thenReturn(2L);

        assertThat(service.position(entry)).isEqualTo(3L);
        verify(repository, times(1)).countAhead(any(), any(), any(), any());
    }

    private WaitlistEntry waiting(TimeRange range) {
        return Fixtures.withId(new WaitlistEntry(room, Fixtures.appUser(user), range));
    }
}
