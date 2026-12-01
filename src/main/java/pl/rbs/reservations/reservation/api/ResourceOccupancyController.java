package pl.rbs.reservations.reservation.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.reservation.api.ReservationDtos.OccupancySlot;
import pl.rbs.reservations.reservation.application.ReservationService;
import pl.rbs.reservations.security.CurrentUser;
import pl.rbs.reservations.security.CurrentUserProvider;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Tag(name = "Zasoby")
@RestController
@RequiredArgsConstructor
public class ResourceOccupancyController {

    private final ReservationService service;
    private final CurrentUserProvider currentUserProvider;

    @Operation(summary = "Zanonimizowany harmonogram zajętości zasobu (bloki czasowe) dla kalendarza")
    @GetMapping("/api/resources/{id}/occupancy")
    public List<OccupancySlot> occupancy(
            @PathVariable UUID id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        CurrentUser user = currentUserProvider.require();
        return service.occupancy(id, new TimeRange(from.toInstant(), to.toInstant())).stream()
                .map(reservation -> OccupancySlot.from(reservation, user.id()))
                .toList();
    }
}
