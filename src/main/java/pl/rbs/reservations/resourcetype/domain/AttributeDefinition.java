package pl.rbs.reservations.resourcetype.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * Definicja pojedynczej cechy w schemacie typu zasobu (przechowywana w JSONB).
 *
 * @param key           klucz w {@code resource.attributes}, np. {@code seats}
 * @param label         etykieta dla interfejsu, np. „Liczba miejsc”
 * @param allowedValues dozwolone wartości dla {@link AttributeType#ENUM}
 * @param min           opcjonalne minimum dla typów liczbowych
 * @param max           opcjonalne maksimum dla typów liczbowych
 */
public record AttributeDefinition(String key, String label, AttributeType type, boolean required,
                                  List<String> allowedValues, BigDecimal min, BigDecimal max) {

    public AttributeDefinition {
        allowedValues = allowedValues == null ? List.of() : List.copyOf(allowedValues);
    }

    public static AttributeDefinition of(String key, AttributeType type, boolean required) {
        return new AttributeDefinition(key, key, type, required, List.of(), null, null);
    }
}
