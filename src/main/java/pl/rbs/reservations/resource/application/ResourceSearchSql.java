package pl.rbs.reservations.resource.application;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Buduje zapytanie SQL wyszukiwarki zasobów. Wszystkie wartości (również klucze cech) trafiają
 * do parametrów wiązanych — do treści SQL nie jest doklejany żaden tekst od użytkownika.
 */
public record ResourceSearchSql(String where, Map<String, Object> params) {

    public static ResourceSearchSql build(ResourceSearchCriteria criteria) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();

        if (!criteria.includeInactive()) {
            conditions.add("r.is_active = TRUE");
        }
        if (criteria.typeId() != null) {
            conditions.add("r.type_id = :typeId");
            params.put("typeId", criteria.typeId());
        }
        if (hasText(criteria.location())) {
            conditions.add("lower(r.location) LIKE :location");
            params.put("location", likePattern(criteria.location()));
        }
        if (hasText(criteria.query())) {
            conditions.add("(lower(r.name) LIKE :q OR lower(coalesce(r.description, '')) LIKE :q)");
            params.put("q", likePattern(criteria.query()));
        }
        for (int i = 0; i < criteria.attributes().size(); i++) {
            conditions.add(attributeCondition(criteria.attributes().get(i), i, params));
        }
        if (criteria.freeIn() != null) {
            conditions.add("""
                    NOT EXISTS (SELECT 1 FROM reservation x
                                WHERE x.resource_id = r.id
                                  AND x.status IN ('PENDING', 'APPROVED')
                                  AND tstzrange(x.start_at, x.end_at) && tstzrange(:freeFrom, :freeTo))""");
            params.put("freeFrom", criteria.freeIn().start().atOffset(ZoneOffset.UTC));
            params.put("freeTo", criteria.freeIn().end().atOffset(ZoneOffset.UTC));
        }
        String where = conditions.isEmpty() ? "TRUE" : String.join(" AND ", conditions);
        return new ResourceSearchSql(where, params);
    }

    public String selectIds(boolean paged) {
        return "SELECT r.id FROM resource r WHERE " + where + " ORDER BY lower(r.name), r.id"
                + (paged ? " LIMIT :limit OFFSET :offset" : "");
    }

    public String count() {
        return "SELECT count(*) FROM resource r WHERE " + where;
    }

    static String attributeCondition(AttributeFilter filter, int index, Map<String, Object> params) {
        String keyParam = "attrKey" + index;
        String valueParam = "attrValue" + index;
        params.put(keyParam, filter.key());
        return switch (filter.operator()) {
            case EQ -> {
                params.put(valueParam, filter.containmentJson());
                yield "r.attributes @> CAST(:" + valueParam + " AS jsonb)";
            }
            case NE -> {
                params.put(valueParam, filter.containmentJson());
                yield "NOT (r.attributes @> CAST(:" + valueParam + " AS jsonb))";
            }
            case LIKE -> {
                params.put(valueParam, likePattern(filter.value()));
                yield "lower(r.attributes ->> :" + keyParam + ") LIKE :" + valueParam;
            }
            case GT, GTE, LT, LTE -> {
                params.put(valueParam, filter.numericValue());
                // CASE chroni przed rzutowaniem tekstu na liczbę (Postgres nie gwarantuje kolejności warunków)
                yield "(CASE WHEN jsonb_typeof(r.attributes -> :" + keyParam + ") = 'number' "
                        + "THEN (r.attributes ->> :" + keyParam + ")::numeric END) "
                        + sqlOperator(filter.operator()) + " :" + valueParam;
            }
        };
    }

    private static String sqlOperator(AttributeFilter.Operator operator) {
        return switch (operator) {
            case GT -> ">";
            case GTE -> ">=";
            case LT -> "<";
            case LTE -> "<=";
            default -> throw new IllegalArgumentException(operator.name());
        };
    }

    static String likePattern(String text) {
        String escaped = text.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private static boolean hasText(String text) {
        return text != null && !text.isBlank();
    }
}
