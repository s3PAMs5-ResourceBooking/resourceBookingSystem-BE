package pl.rbs.reservations.stats;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.config.AppProperties;
import pl.rbs.reservations.resource.domain.AvailabilityWindow;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.stats.StatsRepository.HeatmapCell;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Panel statystyk administratora (F14).
 */
@Service
@RequiredArgsConstructor
public class StatsService {

    static final Duration MAX_RANGE = Duration.ofDays(400);

    private final StatsRepository repository;
    private final ResourceRepository resourceRepository;
    private final AppProperties properties;

    /**
     * Wskaźnik wykorzystania = godziny zarezerwowane / godziny dostępne (wg okien dostępności;
     * zasób bez okien jest dostępny całą dobę). Posortowane od najczęściej używanych.
     */
    @Transactional(readOnly = true)
    public List<Utilization> utilization(TimeRange range, UUID resourceId) {
        checkRange(range);
        List<Resource> resources = resourceId == null
                ? resourceRepository.findAll().stream().filter(Resource::isActive).toList()
                : List.of(resourceRepository.findById(resourceId).orElseThrow(() -> ApiException.notFound(
                ErrorCodes.RESOURCE_NOT_FOUND, "Nie znaleziono zasobu " + resourceId + ".")));
        Map<UUID, Long> reserved = repository.reservedMinutes(range, resourceId);
        return resources.stream()
                .map(resource -> {
                    long available = availableMinutes(resource, range, properties.timeZone());
                    long used = reserved.getOrDefault(resource.getId(), 0L);
                    return new Utilization(resource.getId(), resource.getName(), round(used / 60.0),
                            round(available / 60.0), available == 0 ? 0.0 : round(100.0 * used / available));
                })
                .sorted(Comparator.comparingDouble(Utilization::utilizationPercent).reversed()
                        .thenComparing(Utilization::resourceName))
                .toList();
    }

    @Transactional(readOnly = true)
    public Heatmap heatmap(TimeRange range, UUID resourceId) {
        checkRange(range);
        return Heatmap.of(repository.heatmap(range, properties.timeZone(), resourceId));
    }

    @Transactional(readOnly = true)
    public Summary summary(TimeRange range) {
        checkRange(range);
        return Summary.of(repository.countByStatus(range), repository.averageDecisionMinutes(range));
    }

    /** Minuty w oknach dostępności zasobu przecięte z zakresem (czas lokalny strefy). */
    static long availableMinutes(Resource resource, TimeRange range, ZoneId zone) {
        long total = 0;
        LocalDate day = range.start().atZone(zone).toLocalDate();
        LocalDate last = range.end().atZone(zone).toLocalDate();
        for (; !day.isAfter(last); day = day.plusDays(1)) {
            if (resource.getAvailabilityWindows().isEmpty()) {
                total += overlapMinutes(day.atStartOfDay(zone), day.plusDays(1).atStartOfDay(zone), range);
                continue;
            }
            for (AvailabilityWindow window : resource.getAvailabilityWindows()) {
                if (window.dayOfWeek() == day.getDayOfWeek().getValue()) {
                    total += overlapMinutes(day.atTime(window.startTime()).atZone(zone),
                            day.atTime(window.endTime()).atZone(zone), range);
                }
            }
        }
        return total;
    }

    private static long overlapMinutes(ZonedDateTime from, ZonedDateTime to, TimeRange range) {
        Instant start = from.toInstant().isAfter(range.start()) ? from.toInstant() : range.start();
        Instant end = to.toInstant().isBefore(range.end()) ? to.toInstant() : range.end();
        return end.isAfter(start) ? Duration.between(start, end).toMinutes() : 0;
    }

    private static void checkRange(TimeRange range) {
        if (range.duration().compareTo(MAX_RANGE) > 0) {
            throw ApiException.badRequest(ErrorCodes.INVALID_TIME_RANGE,
                    "Zakres statystyk nie może przekraczać " + MAX_RANGE.toDays() + " dni.");
        }
    }

    static double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    public record Utilization(UUID resourceId, String resourceName, double reservedHours, double availableHours,
                              double utilizationPercent) {
    }

    /**
     * @param matrix  {@code matrix[dzień 0=pon..6=nd][godzina 0..23]} — liczba rezerwacji
     */
    public record Heatmap(long[][] matrix, long total, List<HeatmapCell> cells) {
        static Heatmap of(List<HeatmapCell> cells) {
            long[][] matrix = new long[7][24];
            long total = 0;
            for (HeatmapCell cell : cells) {
                matrix[cell.dayOfWeek() - 1][cell.hour()] += cell.count();
                total += cell.count();
            }
            return new Heatmap(matrix, total, List.copyOf(cells));
        }
    }

    /**
     * @param noShowRatePercent odsetek rezerwacji zatwierdzonych, na które nikt nie przyszedł (NO_SHOW)
     */
    public record Summary(long total, Map<String, Long> byStatus, double rejectionRatePercent,
                          double cancellationRatePercent, double noShowRatePercent, Double averageDecisionMinutes) {
        static Summary of(Map<String, Long> byStatus, Double averageDecisionMinutes) {
            long approved = byStatus.getOrDefault("APPROVED", 0L);
            long rejected = byStatus.getOrDefault("REJECTED", 0L);
            long cancelled = byStatus.getOrDefault("CANCELLED", 0L);
            long noShow = byStatus.getOrDefault("NO_SHOW", 0L);
            long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
            long decided = approved + rejected;
            return new Summary(total, Map.copyOf(byStatus),
                    decided == 0 ? 0.0 : round(100.0 * rejected / decided),
                    total == 0 ? 0.0 : round(100.0 * cancelled / total),
                    approved + noShow == 0 ? 0.0 : round(100.0 * noShow / (approved + noShow)),
                    averageDecisionMinutes == null ? null : round(averageDecisionMinutes));
        }
    }
}
