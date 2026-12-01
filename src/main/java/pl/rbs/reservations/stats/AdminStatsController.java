package pl.rbs.reservations.stats;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.stats.StatsService.Heatmap;
import pl.rbs.reservations.stats.StatsService.Summary;
import pl.rbs.reservations.stats.StatsService.Utilization;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Tag(name = "Administracja — statystyki")
@RestController
@RequestMapping("/api/admin/stats")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminStatsController {

    private final StatsService service;

    @Operation(summary = "Wskaźnik wykorzystania zasobów (godziny zarezerwowane / dostępne)")
    @GetMapping("/utilization")
    public List<Utilization> utilization(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) UUID resourceId) {
        return service.utilization(new TimeRange(from.toInstant(), to.toInstant()), resourceId);
    }

    @Operation(summary = "Heatmapa popularności: dzień tygodnia × godzina")
    @GetMapping("/heatmap")
    public Heatmap heatmap(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) UUID resourceId) {
        return service.heatmap(new TimeRange(from.toInstant(), to.toInstant()), resourceId);
    }

    @Operation(summary = "Podsumowanie: liczby wg statusu, wskaźnik odrzuceń i anulowań, średni czas decyzji")
    @GetMapping("/summary")
    public Summary summary(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        return service.summary(new TimeRange(from.toInstant(), to.toInstant()));
    }
}
