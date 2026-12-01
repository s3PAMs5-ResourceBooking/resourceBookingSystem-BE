package pl.rbs.reservations.resource.infrastructure;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pl.rbs.reservations.resource.application.ResourceSearchSql;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Wykonuje dynamiczne zapytania wyszukiwarki (filtry JSONB), zwracając identyfikatory zasobów.
 */
@Repository
@RequiredArgsConstructor
public class ResourceSearchRepository {

    private final JdbcClient jdbc;

    public List<UUID> findIds(ResourceSearchSql sql, int limit, long offset) {
        Map<String, Object> params = new HashMap<>(sql.params());
        params.put("limit", limit);
        params.put("offset", offset);
        return jdbc.sql(sql.selectIds(true)).params(params).query(UUID.class).list();
    }

    public List<UUID> findAllIds(ResourceSearchSql sql) {
        return jdbc.sql(sql.selectIds(false)).params(sql.params()).query(UUID.class).list();
    }

    public long count(ResourceSearchSql sql) {
        return jdbc.sql(sql.count()).params(sql.params()).query(Long.class).single();
    }
}
