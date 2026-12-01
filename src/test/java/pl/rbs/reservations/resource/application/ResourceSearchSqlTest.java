package pl.rbs.reservations.resource.application;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.resource.application.AttributeFilter.Operator;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ResourceSearchSqlTest {

    @Test
    void defaultSearchReturnsOnlyActiveResources() {
        ResourceSearchSql sql = ResourceSearchSql.build(new ResourceSearchCriteria(null, null, null, null, null, false));

        assertThat(sql.where()).isEqualTo("r.is_active = TRUE");
        assertThat(sql.params()).isEmpty();
    }

    @Test
    void adminSearchIncludesInactive() {
        ResourceSearchSql sql = ResourceSearchSql.build(new ResourceSearchCriteria(null, null, null, null, null, true));

        assertThat(sql.where()).isEqualTo("TRUE");
    }

    @Test
    void textFiltersUseEscapedLikePatterns() {
        UUID typeId = UUID.randomUUID();
        ResourceSearchSql sql = ResourceSearchSql.build(
                new ResourceSearchCriteria(typeId, "Budynek A", "100%_sala", null, null, false));

        assertThat(sql.where()).contains("r.type_id = :typeId", "lower(r.location) LIKE :location",
                "lower(r.name) LIKE :q");
        assertThat(sql.params())
                .containsEntry("typeId", typeId)
                .containsEntry("location", "%budynek a%")
                .containsEntry("q", "%100\\%\\_sala%");
    }

    @Test
    void equalityUsesJsonbContainmentWithBoundValue() {
        ResourceSearchSql sql = ResourceSearchSql.build(new ResourceSearchCriteria(null, null, null,
                List.of(new AttributeFilter("projector", Operator.EQ, "true")), null, false));

        assertThat(sql.where()).contains("r.attributes @> CAST(:attrValue0 AS jsonb)");
        assertThat(sql.params()).containsEntry("attrValue0", "{\"projector\":true}");
    }

    @Test
    void comparisonCastsOnlyNumericJsonValues() {
        ResourceSearchSql sql = ResourceSearchSql.build(new ResourceSearchCriteria(null, null, null,
                List.of(new AttributeFilter("seats", Operator.GTE, "20")), null, false));

        assertThat(sql.where())
                .contains("CASE WHEN jsonb_typeof(r.attributes -> :attrKey0) = 'number'")
                .contains(">= :attrValue0");
        assertThat(sql.params()).containsEntry("attrKey0", "seats");
        assertThat((BigDecimal) sql.params().get("attrValue0")).isEqualByComparingTo("20");
    }

    @Test
    void userInputNeverEntersSqlText() {
        String malicious = "x'); DROP TABLE resource; --";
        ResourceSearchSql sql = ResourceSearchSql.build(new ResourceSearchCriteria(null, malicious, malicious,
                List.of(new AttributeFilter("note", Operator.LIKE, malicious),
                        new AttributeFilter("note", Operator.NE, malicious)), null, false));

        assertThat(sql.where()).doesNotContain("DROP");
        assertThat(sql.selectIds(true)).doesNotContain("DROP");
    }

    @Test
    void availabilityExcludesActiveReservationsOverlappingRange() {
        TimeRange range = new TimeRange(Instant.parse("2026-12-07T11:00:00Z"), Instant.parse("2026-12-07T13:00:00Z"));
        ResourceSearchSql sql = ResourceSearchSql.build(new ResourceSearchCriteria(null, null, null, null, range, false));

        assertThat(sql.where()).contains("NOT EXISTS", "x.status IN ('PENDING', 'APPROVED')",
                "tstzrange(x.start_at, x.end_at) && tstzrange(:freeFrom, :freeTo)");
        assertThat(sql.params().get("freeFrom")).isInstanceOf(OffsetDateTime.class);
    }

    @Test
    void pagedSelectAndCount() {
        ResourceSearchSql sql = ResourceSearchSql.build(new ResourceSearchCriteria(null, null, null, null, null, false));

        assertThat(sql.selectIds(true)).endsWith("LIMIT :limit OFFSET :offset");
        assertThat(sql.selectIds(false)).doesNotContain("LIMIT");
        assertThat(sql.count()).startsWith("SELECT count(*) FROM resource r WHERE");
    }
}
