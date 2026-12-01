package pl.rbs.reservations.notification.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.notification.application.NotificationService.NotificationMessage;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.util.UUID;

/**
 * Rozsyła powiadomienie do wszystkich aktywnych administratorów. Lista pochodzi z lokalnej kopii
 * roli ({@code app_user.is_admin}), odświeżanej przy każdym logowaniu — bez odpytywania Keycloak.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminNotifier {

    private final AppUserRepository userRepository;
    private final NotificationService notificationService;

    /**
     * @param excludedUserId autor zdarzenia — nie powiadamiamy go o jego własnym wniosku
     * @return liczba powiadomionych administratorów
     */
    public int notifyAdmins(NotificationMessage message, UUID excludedUserId) {
        int sent = 0;
        for (AppUser admin : userRepository.findByAdminTrueAndBlockedFalse()) {
            if (admin.getId().equals(excludedUserId)) {
                continue;
            }
            try {
                notificationService.notify(admin.getId(), message);
                sent++;
            } catch (RuntimeException ex) {
                // błąd u jednego administratora nie blokuje powiadomienia pozostałych
                log.error("Nie udało się powiadomić administratora {}", admin.getId(), ex);
            }
        }
        if (sent == 0) {
            log.warn("Brak administratorów do powiadomienia ({}) — żaden admin nie zalogował się jeszcze do aplikacji?",
                    message.category());
        }
        return sent;
    }

    /** Czytelna nazwa autora wniosku do treści powiadomienia. */
    public String displayName(UUID userId) {
        return userRepository.findById(userId)
                .map(AdminNotifier::formatName)
                .orElse("Użytkownik");
    }

    static String formatName(AppUser user) {
        String name = ((user.getFirstName() == null ? "" : user.getFirstName()) + " "
                + (user.getLastName() == null ? "" : user.getLastName())).trim();
        return name.isEmpty() ? user.getEmail() : name + " (" + user.getEmail() + ")";
    }
}
