package pl.rbs.reservations.notification.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.common.PageResponse;
import pl.rbs.reservations.common.Paging;
import pl.rbs.reservations.notification.application.NotificationService;
import pl.rbs.reservations.notification.domain.Notification;
import pl.rbs.reservations.security.CurrentUserProvider;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Tag(name = "Powiadomienia")
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService service;
    private final CurrentUserProvider currentUserProvider;

    @Operation(summary = "Moje powiadomienia in-app (unread=true — tylko nieprzeczytane)")
    @GetMapping("/me")
    public PageResponse<NotificationResponse> mine(@RequestParam(defaultValue = "false") boolean unread,
                                                   @RequestParam(required = false) Integer page,
                                                   @RequestParam(required = false) Integer size) {
        UUID userId = currentUserProvider.require().id();
        return PageResponse.of(service.list(userId, unread, Paging.page(page), Paging.size(size)),
                NotificationResponse::from);
    }

    @Operation(summary = "Liczba nieprzeczytanych powiadomień (licznik w nagłówku aplikacji)")
    @GetMapping("/me/unread-count")
    public Map<String, Long> unreadCount() {
        return Map.of("unread", service.unreadCount(currentUserProvider.require().id()));
    }

    @Operation(summary = "Oznaczenie powiadomienia jako przeczytanego")
    @PostMapping("/{id}/read")
    public NotificationResponse markRead(@PathVariable UUID id) {
        return NotificationResponse.from(service.markRead(currentUserProvider.require().id(), id));
    }

    @Operation(summary = "Oznaczenie wszystkich powiadomień jako przeczytanych")
    @PostMapping("/me/read-all")
    public Map<String, Integer> markAllRead() {
        return Map.of("updated", service.markAllRead(currentUserProvider.require().id()));
    }

    public record NotificationResponse(UUID id, String category, String title, String body, String link,
                                       boolean read, Instant createdAt) {
        static NotificationResponse from(Notification n) {
            return new NotificationResponse(n.getId(), n.getCategory(), n.getTitle(), n.getBody(), n.getLink(),
                    n.isRead(), n.getCreatedAt());
        }
    }
}
