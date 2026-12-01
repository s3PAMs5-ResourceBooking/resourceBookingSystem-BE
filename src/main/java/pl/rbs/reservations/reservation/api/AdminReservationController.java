package pl.rbs.reservations.reservation.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.common.PageResponse;
import pl.rbs.reservations.common.Paging;
import pl.rbs.reservations.reservation.api.ReservationDtos.RejectRequest;
import pl.rbs.reservations.reservation.api.ReservationDtos.ReservationResponse;
import pl.rbs.reservations.reservation.application.ReservationService;
import pl.rbs.reservations.reservation.application.ReservationService.AdminReservationQuery;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.security.CurrentUserProvider;

import java.time.OffsetDateTime;
import java.util.UUID;

@Tag(name = "Administracja — rezerwacje")
@RestController
@RequestMapping("/api/admin/reservations")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminReservationController {

    private final ReservationService service;
    private final CurrentUserProvider currentUserProvider;

    @Operation(summary = "Przegląd rezerwacji z filtrami (np. status=PENDING — kolejka wniosków)")
    @GetMapping
    public PageResponse<ReservationResponse> search(
            @RequestParam(required = false) ReservationStatus status,
            @RequestParam(required = false) UUID resourceId,
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        AdminReservationQuery query = new AdminReservationQuery(status, resourceId, userId,
                from == null ? null : from.toInstant(), to == null ? null : to.toInstant());
        return PageResponse.of(service.search(query, Paging.page(page), Paging.size(size)), ReservationResponse::from);
    }

    @Operation(summary = "Zatwierdzenie wniosku PENDING")
    @PostMapping("/{id}/approve")
    public ReservationResponse approve(@PathVariable UUID id) {
        return ReservationResponse.from(service.approve(currentUserProvider.require(), id));
    }

    @Operation(summary = "Odrzucenie wniosku PENDING z uzasadnieniem — zwalnia termin")
    @PostMapping("/{id}/reject")
    public ReservationResponse reject(@PathVariable UUID id, @Valid @RequestBody RejectRequest request) {
        return ReservationResponse.from(service.reject(currentUserProvider.require(), id, request.reason()));
    }
}
