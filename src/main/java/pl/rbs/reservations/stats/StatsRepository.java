package pl.rbs.reservations.stats;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pl.rbs.reservations.common.TimeRange;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agregacje SQL na tabeli {@code reservation}. Liczone są wyłącznie rezerwacje APPROVED.
 */
@Repository
@RequiredArgsConstructor
public class StatsRepository {

    private final JdbcClient jdbc;

    /** Zarezerwowane minuty per zasób, przycięte do granic zakresu. */
    public Map<UUID, Long> reservedMinutes(TimeRange range, UUID resourceId) {
        String sql = """
                SELECT resource_id,
                       CAST(SUM(EXTRACT(EPOCH FROM (LEAST(end_at, :to) - GREATEST(start_at, :from))) / 60) AS BIGINT)
                           AS minutes
                FROM reservation
                WHERE status = 'APPROVED' AND start_at < :to AND end_at > :from
                """ + (resourceId == null ? "" : " AND resource_id = :resourceId") + " GROUP BY resource_id";
        Map<UUID, Long> result = new HashMap<>();
        params(jdbc.sql(sql), range, resourceId)
                .query((rs, row) -> Map.entry(rs.getObject("resource_id", UUID.class), rs.getLong("minutes")))
                .list()
                .forEach(e -> result.put(e.getKey(), e.getValue()));
        return result;
    }

    /** Liczba rozpoczętych rezerwacji wg dnia tygodnia ISO (1–7) i godziny (0–23) czasu lokalnego. */
    public List<HeatmapCell> heatmap(TimeRange range, ZoneId zone, UUID resourceId) {
        String sql = """
                SELECT CAST(EXTRACT(ISODOW FROM start_at AT TIME ZONE :zone) AS INT) AS dow,
                       CAST(EXTRACT(HOUR FROM start_at AT TIME ZONE :zone) AS INT) AS hour,
                       COUNT(*) AS cnt
                FROM reservation
                WHERE status = 'APPROVED' AND start_at >= :from AND start_at < :to
                """ + (resourceId == null ? "" : " AND resource_id = :resourceId") + " GROUP BY 1, 2";
        return params(jdbc.sql(sql).param("zone", zone.getId()), range, resourceId)
                .query((rs, row) -> new HeatmapCell(rs.getInt("dow"), rs.getInt("hour"), rs.getLong("cnt")))
                .list();
    }

    /** Liczba rezerwacji wg statusu (termin rozpoczęcia w zakresie). */
    public Map<String, Long> countByStatus(TimeRange range) {
        Map<String, Long> result = new HashMap<>();
        params(jdbc.sql("""
                SELECT status, COUNT(*) AS cnt FROM reservation
                WHERE start_at >= :from AND start_at < :to
                GROUP BY status"""), range, null)
                .query((rs, row) -> Map.entry(rs.getString("status"), rs.getLong("cnt")))
                .list()
                .forEach(e -> result.put(e.getKey(), e.getValue()));
        return result;
    }

    /** Średni czas od złożenia wniosku do decyzji administratora (bez decyzji automatycznych). */
    public Double averageDecisionMinutes(TimeRange range) {
        return params(jdbc.sql("""
                SELECT AVG(EXTRACT(EPOCH FROM (decided_at - created_at)) / 60) FROM reservation
                WHERE decided_at IS NOT NULL AND decided_by IS NOT NULL
                  AND start_at >= :from AND start_at < :to"""), range, null)
                .query(Double.class).optional().orElse(null);
    }

    private static JdbcClient.StatementSpec params(JdbcClient.StatementSpec spec, TimeRange range, UUID resourceId) {
        JdbcClient.StatementSpec result = spec
                .param("from", range.start().atOffset(ZoneOffset.UTC))
                .param("to", range.end().atOffset(ZoneOffset.UTC));
        return resourceId == null ? result : result.param("resourceId", resourceId);
    }

    public record HeatmapCell(int dayOfWeek, int hour, long count) {
    }
}
