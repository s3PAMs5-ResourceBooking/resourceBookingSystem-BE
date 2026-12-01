package pl.rbs.reservations.reservation.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.api.ReservationDtos.CreateReservationRequest;
import pl.rbs.reservations.reservation.api.ReservationDtos.ReservationResponse;
import pl.rbs.reservations.reservation.api.ReservationDtos.UpdateReservationRequest;
import pl.rbs.reservations.reservation.application.ReservationService;
import pl.rbs.reservations.reservation.application.ReservationService.CreateReservationCommand;
import pl.rbs.reservations.reservation.application.ReservationService.RescheduleCommand;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.security.CurrentUserProvider;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Tag(name = "Rezerwacje")
@RestController
@RequestMapping("/api/reservations")
@RequiredArgsConstructor
public class ReservationController {

    static final Duration DEFAULT_PAST = Duration.ofDays(31);
    static final Duration DEFAULT_FUTURE = Duration.ofDays(366);

    private final ReservationService service;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    @Operation(summary = "Rezerwacja zasobu (APPROVED albo PENDING, gdy zasób wymaga akceptacji)")
    @PostMapping
    public ResponseEntity<ReservationResponse> create(@Valid @RequestBody CreateReservationRequest request) {
        ReservationResponse body = ReservationResponse.from(service.create(currentUserProvider.require(),
                new CreateReservationCommand(request.resourceId(), request.startAt().toInstant(),
                        request.endAt().toInstant(), request.title().trim())));
        return ResponseEntity.created(URI.create("/api/reservations/" + body.id())).body(body);
    }

    @Operation(summary = "Moje rezerwacje w zakresie (domyślnie: miesiąc wstecz – rok naprzód) do widoku kalendarza")
    @GetMapping("/me")
    public List<ReservationResponse> mine(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) Set<ReservationStatus> status) {
        CurrentUser user = currentUserProvider.require();
        return service.listForUser(user.id(), range(from, to),
                        status == null || status.isEmpty() ? EnumSet.allOf(ReservationStatus.class) : status)
                .stream().map(ReservationResponse::from).toList();
    }

    @Operation(summary = "Szczegóły rezerwacji (własnej; administrator — dowolnej)")
    @GetMapping("/{id}")
    public ReservationResponse get(@PathVariable UUID id) {
        return ReservationResponse.from(service.get(currentUserProvider.require(), id));
    }

    @Operation(summary = "Zmiana terminu lub tytułu (pole version chroni przed równoległą edycją)")
    @PutMapping("/{id}")
    public ReservationResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateReservationRequest request) {
        return ReservationResponse.from(service.reschedule(currentUserProvider.require(), id,
                new RescheduleCommand(request.startAt().toInstant(), request.endAt().toInstant(),
                        request.title().trim(), request.version())));
    }

    @Operation(summary = "Potwierdzenie obecności (check-in): od 15 min przed do 15 min po rozpoczęciu. "
            + "Bez potwierdzenia rezerwacja zasobu wymagającego check-in przechodzi w NO_SHOW")
    @PostMapping("/{id}/check-in")
    public ReservationResponse checkIn(@PathVariable UUID id) {
        return ReservationResponse.from(service.checkIn(currentUserProvider.require(), id));
    }

    @Operation(summary = "Anulowanie rezerwacji — zwalnia termin i powiadamia listę oczekujących")
    @DeleteMapping("/{id}")
    public ReservationResponse cancel(@PathVariable UUID id) {
        return ReservationResponse.from(service.cancel(currentUserProvider.require(), id));
    }

    TimeRange range(OffsetDateTime from, OffsetDateTime to) {
        Instant now = clock.instant();
        Instant start = from == null ? now.minus(DEFAULT_PAST) : from.toInstant();
        Instant end = to == null ? start.plus(DEFAULT_PAST).plus(DEFAULT_FUTURE) : to.toInstant();
        return new TimeRange(start, end);
    }
}
