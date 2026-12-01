package pl.rbs.reservations.notification.application;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.notification.application.NotificationService.NotificationMessage;
import pl.rbs.reservations.testsupport.Fixtures;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminNotifierTest {

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final AdminNotifier notifier = new AdminNotifier(users, notifications);

    private final NotificationMessage message = new NotificationMessage("APPROVAL_REQUESTED", "Nowy wniosek",
            "treść", "/admin/reservations?status=PENDING");

    @Test
    void notifiesEveryActiveAdmin() {
        AppUser anna = admin("anna");
        AppUser piotr = admin("piotr");
        when(users.findByAdminTrueAndBlockedFalse()).thenReturn(List.of(anna, piotr));

        assertThat(notifier.notifyAdmins(message, UUID.randomUUID())).isEqualTo(2);
        verify(notifications).notify(anna.getId(), message);
        verify(notifications).notify(piotr.getId(), message);
    }

    @Test
    void requesterIsNotNotifiedAboutOwnRequest() {
        AppUser anna = admin("anna");
        when(users.findByAdminTrueAndBlockedFalse()).thenReturn(List.of(anna));

        assertThat(notifier.notifyAdmins(message, anna.getId())).isZero();
        verify(notifications, never()).notify(any(), any());
    }

    @Test
    void failureForOneAdminDoesNotStopOthers() {
        AppUser anna = admin("anna");
        AppUser piotr = admin("piotr");
        when(users.findByAdminTrueAndBlockedFalse()).thenReturn(List.of(anna, piotr));
        when(notifications.notify(eq(anna.getId()), any())).thenThrow(new IllegalStateException("db"));

        assertThat(notifier.notifyAdmins(message, null)).isEqualTo(1);
        verify(notifications).notify(piotr.getId(), message);
    }

    @Test
    void noAdminsMeansNothingSent() {
        assertThat(notifier.notifyAdmins(message, null)).isZero();
    }

    @Test
    void displayNameUsesNameAndEmail() {
        AppUser jan = Fixtures.appUser(Fixtures.user());
        when(users.findById(jan.getId())).thenReturn(Optional.of(jan));

        assertThat(notifier.displayName(jan.getId())).isEqualTo("Jan Testowy (jan@test.local)");
        assertThat(notifier.displayName(UUID.randomUUID())).isEqualTo("Użytkownik");
    }

    @Test
    void displayNameFallsBackToEmail() {
        assertThat(AdminNotifier.formatName(new AppUser("kc", "x@test.local"))).isEqualTo("x@test.local");
    }

    private static AppUser admin(String name) {
        AppUser user = Fixtures.withId(new AppUser("kc-" + name, name + "@test.local"));
        user.setAdmin(true);
        return user;
    }
}
