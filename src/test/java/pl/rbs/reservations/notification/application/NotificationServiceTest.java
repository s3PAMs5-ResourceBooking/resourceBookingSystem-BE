package pl.rbs.reservations.notification.application;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.notification.application.NotificationService.NotificationMessage;
import pl.rbs.reservations.notification.domain.Notification;
import pl.rbs.reservations.notification.infrastructure.NotificationRepository;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.testsupport.Fixtures;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotificationServiceTest {

    private final NotificationRepository repository = mock(NotificationRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final EmailSender email = mock(EmailSender.class);
    private final NotificationService service = new NotificationService(repository, users, email, Fixtures.clock());

    private final CurrentUser user = Fixtures.user();
    private final NotificationMessage message = new NotificationMessage("RESERVATION_APPROVED",
            "Rezerwacja zatwierdzona", "Treść", "/reservations/1");

    @Test
    void createsInAppNotificationAndSendsEmail() {
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(users.findById(user.id())).thenReturn(Optional.of(Fixtures.appUser(user)));
        when(email.send(eq(user.email()), anyString(), anyString(), anyString(), anyString())).thenReturn(true);

        Notification notification = service.notify(user.id(), message);

        assertThat(notification.getUserId()).isEqualTo(user.id());
        assertThat(notification.getCategory()).isEqualTo("RESERVATION_APPROVED");
        assertThat(notification.getEmailSentAt()).isEqualTo(Fixtures.NOW);
        assertThat(notification.isRead()).isFalse();
    }

    @Test
    void emailFailureKeepsInAppNotification() {
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(users.findById(user.id())).thenReturn(Optional.of(Fixtures.appUser(user)));

        Notification notification = service.notify(user.id(), message);

        assertThat(notification.getEmailSentAt()).isNull();
        verify(repository).save(any());
    }

    @Test
    void unknownUserGetsNoEmail() {
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.notify(UUID.randomUUID(), message);

        verify(email, never()).send(any(), any(), any(), any(), any());
    }

    @Test
    void markReadOnlyForOwnNotification() {
        UUID id = UUID.randomUUID();
        when(repository.findByIdAndUserId(id, user.id())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markRead(user.id(), id)).extracting("code").isEqualTo("NOTIFICATION_NOT_FOUND");
    }

    @Test
    void markReadSetsTimestampOnce() {
        Notification notification = new Notification(user.id(), "X", "t", "b", null);
        UUID id = UUID.randomUUID();
        when(repository.findByIdAndUserId(id, user.id())).thenReturn(Optional.of(notification));

        service.markRead(user.id(), id);
        notification.markRead(Fixtures.NOW.plusSeconds(100));

        assertThat(notification.getReadAt()).isEqualTo(Fixtures.NOW);
    }
}
