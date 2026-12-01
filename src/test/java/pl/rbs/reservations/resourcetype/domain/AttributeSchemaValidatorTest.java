package pl.rbs.reservations.resourcetype.domain;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.ApiException;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttributeSchemaValidatorTest {

    private final AttributeSchemaValidator validator = new AttributeSchemaValidator();

    @Test
    void acceptsValidSchema() {
        assertThatCode(() -> validator.validate(List.of(
                AttributeDefinition.of("seats", AttributeType.INTEGER, true),
                new AttributeDefinition("fuel", "Paliwo", AttributeType.ENUM, false,
                        List.of("PB95", "ON", "EV"), null, null))))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsDuplicateKeys() {
        assertSchemaError(List.of(
                AttributeDefinition.of("seats", AttributeType.INTEGER, true),
                AttributeDefinition.of("seats", AttributeType.STRING, false)));
    }

    @Test
    void rejectsKeysThatBreakSearchParameters() {
        assertSchemaError(List.of(AttributeDefinition.of("seat.count", AttributeType.INTEGER, true)));
        assertSchemaError(List.of(AttributeDefinition.of("1seats", AttributeType.INTEGER, true)));
    }

    @Test
    void enumRequiresAllowedValues() {
        assertSchemaError(List.of(AttributeDefinition.of("fuel", AttributeType.ENUM, false)));
    }

    @Test
    void allowedValuesOnlyForEnum() {
        assertSchemaError(List.of(new AttributeDefinition("note", "Uwagi", AttributeType.STRING, false,
                List.of("a"), null, null)));
    }

    @Test
    void rangeOnlyForNumbersAndMustBeOrdered() {
        assertSchemaError(List.of(new AttributeDefinition("note", "Uwagi", AttributeType.STRING, false,
                List.of(), BigDecimal.ONE, null)));
        assertSchemaError(List.of(new AttributeDefinition("seats", "Miejsca", AttributeType.INTEGER, false,
                List.of(), BigDecimal.TEN, BigDecimal.ONE)));
    }

    @Test
    void missingTypeIsRejected() {
        assertSchemaError(List.of(new AttributeDefinition("seats", "Miejsca", null, false, null, null, null)));
    }

    private void assertSchemaError(List<AttributeDefinition> schema) {
        assertThatThrownBy(() -> validator.validate(schema))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("INVALID_ATTRIBUTE_SCHEMA");
    }
}
