package pl.rbs.reservations.waitlist.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.common.PageResponse;
import pl.rbs.reservations.common.Paging;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.security.CurrentUserProvider;
import pl.rbs.reservations.waitlist.application.WaitlistService;
import pl.rbs.reservations.waitlist.domain.WaitlistEntry;
import pl.rbs.reservations.waitlist.domain.WaitlistStatus;

import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

@Tag(name = "Lista oczekujących")
@RestController
@RequiredArgsConstructor
public class WaitlistController {

    private final WaitlistService service;
    private final CurrentUserProvider currentUserProvider;

    @Operation(summary = "Zapis na listę oczekujących na zajęty termin")
    @PostMapping("/api/waitlist")
    public ResponseEntity<WaitlistResponse> join(@Valid @RequestBody JoinRequest request) {
        WaitlistEntry entry = service.join(currentUserProvider.require(), request.resourceId(),
                new TimeRange(request.startAt().toInstant(), request.endAt().toInstant()));
        return ResponseEntity.created(URI.create("/api/waitlist/" + entry.getId()))
                .body(WaitlistResponse.from(entry, service.position(entry)));
    }

    @Operation(summary = "Moje wpisy na listach oczekujących")
    @GetMapping("/api/waitlist/me")
    public PageResponse<WaitlistResponse> mine(@RequestParam(required = false) Integer page,
                                               @RequestParam(required = false) Integer size) {
        CurrentUser user = currentUserProvider.require();
        return PageResponse.of(service.mine(user.id(), Paging.page(page), Paging.size(size)),
                entry -> WaitlistResponse.from(entry, service.position(entry)));
    }

    @Operation(summary = "Rezygnacja z oczekiwania")
    @DeleteMapping("/api/waitlist/{id}")
    public WaitlistResponse leave(@PathVariable UUID id) {
        return WaitlistResponse.from(service.leave(currentUserProvider.require(), id), null);
    }

    @Operation(summary = "Kolejka oczekujących na zasób (administrator)")
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/api/admin/resources/{resourceId}/waitlist")
    public PageResponse<WaitlistResponse> forResource(@PathVariable UUID resourceId,
                                                      @RequestParam(required = false) Integer page,
                                                      @RequestParam(required = false) Integer size) {
        return PageResponse.of(service.forResource(resourceId, Paging.page(page), Paging.size(size)),
                entry -> WaitlistResponse.from(entry, service.position(entry)));
    }

    public record JoinRequest(@NotNull UUID resourceId, @NotNull OffsetDateTime startAt,
                              @NotNull OffsetDateTime endAt) {
    }

    /**
     * @param position  miejsce w kolejce (1 = następny); {@code null}, gdy wpis nie czeka
     * @param holdUntil koniec okna wyłączności dla statusu NOTIFIED
     */
    public record WaitlistResponse(UUID id, UUID resourceId, String resourceName, UUID userId, String userEmail,
                                   Instant startAt, Instant endAt, WaitlistStatus status, Long position,
                                   Instant notifiedAt, Instant holdUntil, UUID fulfilledReservationId,
                                   Instant createdAt) {
        static WaitlistResponse from(WaitlistEntry e, Long position) {
            return new WaitlistResponse(e.getId(), e.getResource().getId(), e.getResource().getName(),
                    e.getUser().getId(), e.getUser().getEmail(), e.getStartAt(), e.getEndAt(), e.getStatus(),
                    position, e.getNotifiedAt(), e.getExpiresAt(), e.getFulfilledReservationId(), e.getCreatedAt());
        }
    }
}
