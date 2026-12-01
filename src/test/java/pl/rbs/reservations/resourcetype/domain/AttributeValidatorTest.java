package pl.rbs.reservations.resourcetype.domain;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.ApiException;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttributeValidatorTest {

    private final AttributeValidator validator = new AttributeValidator();

    private final List<AttributeDefinition> roomSchema = List.of(
            new AttributeDefinition("seats", "Miejsca", AttributeType.INTEGER, true, List.of(),
                    BigDecimal.ONE, BigDecimal.valueOf(500)),
            AttributeDefinition.of("projector", AttributeType.BOOLEAN, false),
            AttributeDefinition.of("area", AttributeType.DECIMAL, false),
            AttributeDefinition.of("note", AttributeType.STRING, false),
            new AttributeDefinition("board", "Tablica", AttributeType.ENUM, false,
                    List.of("WHITE", "CHALK"), null, null));

    @Test
    void acceptsAndNormalizesValidValues() {
        Map<String, Object> result = validator.validate(Map.of(
                "seats", 30, "projector", true, "area", 42.5, "note", "okna na południe", "board", "WHITE"),
                roomSchema);

        assertThat(result)
                .containsEntry("seats", 30L)
                .containsEntry("projector", true)
                .containsEntry("area", new BigDecimal("42.5"))
                .containsEntry("note", "okna na południe")
                .containsEntry("board", "WHITE");
    }

    @Test
    void integerWrittenAsWholeDecimalIsAccepted() {
        assertThat(validator.validate(Map.of("seats", 30.0), roomSchema)).containsEntry("seats", 30L);
    }

    @Test
    void textInIntegerFieldIsRejected() {
        // US-04: seats = "dużo" -> 422 INVALID_ATTRIBUTE_VALUE
        assertThatThrownBy(() -> validator.validate(Map.of("seats", "dużo"), roomSchema))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getStatus().value()).isEqualTo(422);
                    assertThat(api.getCode()).isEqualTo("INVALID_ATTRIBUTE_VALUE");
                    assertThat(api.getProperties()).containsKey("errors");
                });
    }

    @Test
    void fractionInIntegerFieldIsRejected() {
        assertThatThrownBy(() -> validator.validate(Map.of("seats", 2.5), roomSchema))
                .extracting("code").isEqualTo("INVALID_ATTRIBUTE_VALUE");
    }

    @Test
    void missingRequiredAttributeIsRejected() {
        assertThatThrownBy(() -> validator.validate(Map.of("projector", true), roomSchema))
                .extracting("code").isEqualTo("MISSING_ATTRIBUTE");
    }

    @Test
    void unknownAttributeIsRejected() {
        assertThatThrownBy(() -> validator.validate(Map.of("seats", 10, "color", "red"), roomSchema))
                .extracting("code").isEqualTo("UNKNOWN_ATTRIBUTE");
    }

    @Test
    void valueOutsideRangeIsRejected() {
        assertThatThrownBy(() -> validator.validate(Map.of("seats", 0), roomSchema))
                .extracting("code").isEqualTo("INVALID_ATTRIBUTE_VALUE");
        assertThatThrownBy(() -> validator.validate(Map.of("seats", 501), roomSchema))
                .extracting("code").isEqualTo("INVALID_ATTRIBUTE_VALUE");
    }

    @Test
    void enumValueOutsideAllowedListIsRejected() {
        assertThatThrownBy(() -> validator.validate(Map.of("seats", 10, "board", "GLASS"), roomSchema))
                .extracting("code").isEqualTo("INVALID_ATTRIBUTE_VALUE");
    }

    @Test
    void stringBooleanIsRejected() {
        assertThatThrownBy(() -> validator.validate(Map.of("seats", 10, "projector", "true"), roomSchema))
                .extracting("code").isEqualTo("INVALID_ATTRIBUTE_VALUE");
    }

    @Test
    void nullOptionalValueIsDropped() {
        Map<String, Object> input = new HashMap<>();
        input.put("seats", 10);
        input.put("note", null);

        assertThat(validator.validate(input, roomSchema)).containsOnlyKeys("seats");
    }

    @Test
    void reportsAllErrorsAtOnce() {
        assertThatThrownBy(() -> validator.validate(Map.of("projector", "x", "foo", 1), roomSchema))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat((List<?>) ((ApiException) ex).getProperties().get("errors")).hasSize(3));
    }
}
