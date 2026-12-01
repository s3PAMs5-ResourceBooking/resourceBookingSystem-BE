package pl.rbs.reservations.waitlist.application;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import pl.rbs.reservations.audit.AuditService;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.infrastructure.ReservationRepository;
import pl.rbs.reservations.reservation.rules.ReservationPolicyValidator;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.domain.ResourceDeactivated;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.testsupport.Fixtures;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;
import pl.rbs.reservations.waitlist.domain.WaitlistEntry;
import pl.rbs.reservations.waitlist.domain.WaitlistStatus;
import pl.rbs.reservations.waitlist.infrastructure.WaitlistRepository;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pl.rbs.reservations.testsupport.Fixtures.NOW;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class WaitlistSystemActionsTest {

    private final WaitlistRepository repository = mock(WaitlistRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final AuditService audit = mock(AuditService.class);
    private final WaitlistService service = new WaitlistService(repository, mock(ReservationRepository.class),
            mock(ResourceRepository.class), mock(AppUserRepository.class), new ReservationPolicyValidator(List.of()),
            events, Fixtures.properties(), Fixtures.clock(), audit);

    private final Resource room = Fixtures.room("Aula A-244");
    private final TimeRange slot = new TimeRange(warsaw("2026-12-07T10:00"), warsaw("2026-12-07T12:00"));

    @Test
    void deactivatedResourceCancelsQueueAndInformsWaitingUsers() {
        WaitlistEntry waiting = entry();
        WaitlistEntry notified = entry();
        notified.offer(NOW, Duration.ofMinutes(30));
        when(repository.findByResourceIdAndStatusIn(room.getId(), WaitlistStatus.ACTIVE))
                .thenReturn(List.of(waiting, notified));
        UUID adminId = UUID.randomUUID();

        int cancelled = service.cancelForDeactivatedResource(new ResourceDeactivated(room.getId(), room.getName(),
                adminId));

        assertThat(cancelled).isEqualTo(2);
        assertThat(waiting.getStatus()).isEqualTo(WaitlistStatus.CANCELLED);
        assertThat(notified.getStatus()).isEqualTo(WaitlistStatus.CANCELLED);
        ArgumentCaptor<WaitlistEvents.EntryCancelled> captor = ArgumentCaptor.forClass(WaitlistEvents.EntryCancelled.class);
        verify(events, times(2)).publishEvent(captor.capture());
        assertThat(captor.getValue().reason()).contains("Aula A-244");
        verify(audit).record(eq(adminId), eq("WAITLIST_CANCELLED_RESOURCE_DEACTIVATED"), eq("WAITLIST_ENTRY"),
                eq(waiting.getId()), anyMap());
    }

    @Test
    void offerAndExpiryAreAuditedAsSystemActions() {
        WaitlistEntry entry = entry();
        when(repository.lockNextCandidate(any(), any(), any(), any())).thenReturn(Optional.of(entry), Optional.empty());

        service.processRelease(room.getId(), slot);

        verify(audit).record(isNull(), eq("WAITLIST_SLOT_OFFERED"), eq("WAITLIST_ENTRY"), eq(entry.getId()), anyMap());

        when(repository.findByStatusAndExpiresAtLessThanEqual(WaitlistStatus.NOTIFIED, NOW)).thenReturn(List.of(entry));
        service.expireHolds();

        verify(audit).record(isNull(), eq("WAITLIST_HOLD_EXPIRED"), eq("WAITLIST_ENTRY"), eq(entry.getId()), anyMap());
    }

    private WaitlistEntry entry() {
        return Fixtures.withId(new WaitlistEntry(room, Fixtures.appUser(Fixtures.user()), slot));
    }
}
