package pl.rbs.reservations.reservation.series;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.reservation.api.ReservationDtos.ReservationResponse;
import pl.rbs.reservations.reservation.series.SeriesService.SeriesCommand;
import pl.rbs.reservations.reservation.series.SeriesService.SeriesOccurrence;
import pl.rbs.reservations.reservation.series.SeriesService.SeriesResult;
import pl.rbs.reservations.security.CurrentUserProvider;

import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Tag(name = "Rezerwacje cykliczne")
@RestController
@RequestMapping("/api/reservations/series")
@RequiredArgsConstructor
public class SeriesController {

    private final SeriesService service;
    private final CurrentUserProvider currentUserProvider;

    @Operation(summary = "Podgląd wystąpień serii RRULE i ich konfliktów (bez zapisu)")
    @PostMapping("/preview")
    public List<SeriesOccurrence> preview(@Valid @RequestBody SeriesRequest request) {
        return service.preview(currentUserProvider.require(), request.toCommand());
    }

    @Operation(summary = "Utworzenie całej serii — wszystko albo nic")
    @PostMapping
    public ResponseEntity<SeriesResponse> create(@Valid @RequestBody SeriesRequest request) {
        SeriesResponse body = SeriesResponse.from(service.create(currentUserProvider.require(), request.toCommand()));
        return ResponseEntity.created(URI.create("/api/reservations/series/" + body.id())).body(body);
    }

    @Operation(summary = "Seria wraz z wystąpieniami")
    @GetMapping("/{id}")
    public SeriesResponse get(@PathVariable UUID id) {
        return SeriesResponse.from(service.get(currentUserProvider.require(), id));
    }

    @Operation(summary = "Anulowanie przyszłych wystąpień serii")
    @DeleteMapping("/{id}")
    public SeriesResponse cancel(@PathVariable UUID id) {
        return SeriesResponse.from(service.cancel(currentUserProvider.require(), id));
    }

    public record SeriesRequest(@NotNull UUID resourceId, @NotNull OffsetDateTime firstStartAt,
                                @Positive int durationMin, @NotBlank @Size(max = 500) String rrule,
                                @NotBlank @Size(max = 200) String title) {
        SeriesCommand toCommand() {
            return new SeriesCommand(resourceId, firstStartAt, durationMin, rrule, title.trim());
        }
    }

    public record SeriesResponse(UUID id, UUID resourceId, String rrule, int durationMin, String timeZone,
                                 String title, Instant cancelledAt, List<ReservationResponse> reservations) {
        static SeriesResponse from(SeriesResult result) {
            var s = result.series();
            return new SeriesResponse(s.getId(), s.getResource().getId(), s.getRrule(), s.getDurationMin(),
                    s.getTimeZone(), s.getTitle(), s.getCancelledAt(),
                    result.reservations().stream().map(ReservationResponse::from).toList());
        }
    }
}
