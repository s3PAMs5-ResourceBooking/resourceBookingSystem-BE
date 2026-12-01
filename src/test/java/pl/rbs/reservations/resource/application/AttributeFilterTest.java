package pl.rbs.reservations.resource.application;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.resource.application.AttributeFilter.Operator;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttributeFilterTest {

    @Test
    void parsesOnlyAttributeParameters() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("typeId", "x");
        params.put("attr.seats.gte", "20");
        params.put("attr.projector", "true");
        params.put("page", "0");

        List<AttributeFilter> filters = AttributeFilter.fromParams(params);

        assertThat(filters).containsExactly(
                new AttributeFilter("seats", Operator.GTE, "20"),
                new AttributeFilter("projector", Operator.EQ, "true"));
    }

    @Test
    void comparisonRequiresNumber() {
        assertThatThrownBy(() -> AttributeFilter.fromParams(Map.of("attr.seats.gte", "dużo")))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("INVALID_ATTRIBUTE_FILTER");
    }

    @Test
    void rejectsUnknownOperatorAndInvalidKey() {
        assertThatThrownBy(() -> AttributeFilter.fromParams(Map.of("attr.seats.between", "1")))
                .extracting("code").isEqualTo("INVALID_ATTRIBUTE_FILTER");
        assertThatThrownBy(() -> AttributeFilter.fromParams(Map.of("attr.se'ats", "1")))
                .extracting("code").isEqualTo("INVALID_ATTRIBUTE_FILTER");
    }

    @Test
    void jsonValueGuessesType() {
        assertThat(new AttributeFilter("projector", Operator.EQ, "TRUE").jsonValue()).isEqualTo("true");
        assertThat(new AttributeFilter("seats", Operator.EQ, "20").jsonValue()).isEqualTo("20");
        assertThat(new AttributeFilter("area", Operator.EQ, "12.50").jsonValue()).isEqualTo("12.50");
        assertThat(new AttributeFilter("board", Operator.EQ, "WHITE").jsonValue()).isEqualTo("\"WHITE\"");
    }

    @Test
    void containmentJsonEscapesText() {
        AttributeFilter filter = new AttributeFilter("note", Operator.EQ, "a\"b\\c\n");

        assertThat(filter.containmentJson()).isEqualTo("{\"note\":\"a\\\"b\\\\c\\n\"}");
    }

    @Test
    void numericValue() {
        assertThat(new AttributeFilter("seats", Operator.GT, " 10 ").numericValue()).isEqualByComparingTo(BigDecimal.TEN);
        assertThat(new AttributeFilter("seats", Operator.GT, "x").numericValue()).isNull();
    }
}
