package pl.rbs.reservations.notification.application;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.notification.domain.Notification;
import pl.rbs.reservations.notification.infrastructure.NotificationRepository;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.time.Clock;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository repository;
    private final AppUserRepository userRepository;
    private final EmailSender emailSender;
    private final Clock clock;

    /**
     * Tworzy powiadomienie in-app i wysyła jego treść e-mailem.
     */
    @Transactional
    public Notification notify(UUID userId, NotificationMessage message) {
        Notification notification = repository.save(new Notification(userId, message.category(), message.title(),
                message.body(), message.link()));
        userRepository.findById(userId).ifPresent(user -> {
            if (emailSender.send(user.getEmail(), "[Rezerwacje] " + message.title(), message.title(), message.body(),
                    message.link())) {
                notification.markEmailSent(clock.instant());
            }
        });
        return notification;
    }

    @Transactional(readOnly = true)
    public Page<Notification> list(UUID userId, boolean unreadOnly, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size);
        return unreadOnly
                ? repository.findByUserIdAndReadAtIsNullOrderByCreatedAtDesc(userId, pageable)
                : repository.findByUserIdOrderByCreatedAtDesc(userId, pageable);
    }

    @Transactional(readOnly = true)
    public long unreadCount(UUID userId) {
        return repository.countByUserIdAndReadAtIsNull(userId);
    }

    @Transactional
    public Notification markRead(UUID userId, UUID notificationId) {
        Notification notification = repository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOTIFICATION_NOT_FOUND,
                        "Nie znaleziono powiadomienia " + notificationId + "."));
        notification.markRead(clock.instant());
        return notification;
    }

    @Transactional
    public int markAllRead(UUID userId) {
        return repository.markAllRead(userId, clock.instant());
    }

    public record NotificationMessage(String category, String title, String body, String link) {
    }
}
