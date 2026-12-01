package pl.rbs.reservations.resourcetype.domain;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Waliduje wartości cech zasobu względem schematu typu i zwraca je w postaci znormalizowanej
 * (liczby całkowite jako {@code Long}, dziesiętne jako {@code BigDecimal}).
 */
@Component
public class AttributeValidator {

    public Map<String, Object> validate(Map<String, Object> values, List<AttributeDefinition> schema) {
        Map<String, Object> input = values == null ? Map.of() : values;
        List<Map<String, String>> errors = new ArrayList<>();
        Map<String, Object> normalized = new LinkedHashMap<>();

        for (String key : input.keySet()) {
            if (schema.stream().noneMatch(def -> def.key().equals(key))) {
                errors.add(error(key, ErrorCodes.UNKNOWN_ATTRIBUTE, "Cecha nie występuje w schemacie typu zasobu."));
            }
        }
        for (AttributeDefinition def : schema) {
            Object value = input.get(def.key());
            if (value == null) {
                if (def.required()) {
                    errors.add(error(def.key(), ErrorCodes.MISSING_ATTRIBUTE, "Cecha jest wymagana."));
                }
                continue;
            }
            try {
                normalized.put(def.key(), normalize(def, value));
            } catch (IllegalArgumentException ex) {
                errors.add(error(def.key(), ErrorCodes.INVALID_ATTRIBUTE_VALUE, ex.getMessage()));
            }
        }
        if (!errors.isEmpty()) {
            String code = errors.getFirst().get("code");
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, "Niepoprawne cechy zasobu",
                    "Wartości cech nie są zgodne ze schematem typu zasobu.", Map.of("errors", errors));
        }
        return normalized;
    }

    static Object normalize(AttributeDefinition def, Object value) {
        return switch (def.type()) {
            case STRING -> {
                if (!(value instanceof String s)) {
                    throw new IllegalArgumentException("Oczekiwano tekstu.");
                }
                yield s;
            }
            case BOOLEAN -> {
                if (!(value instanceof Boolean b)) {
                    throw new IllegalArgumentException("Oczekiwano wartości logicznej true/false.");
                }
                yield b;
            }
            case ENUM -> {
                if (!(value instanceof String s) || !def.allowedValues().contains(s)) {
                    throw new IllegalArgumentException("Dozwolone wartości: " + def.allowedValues() + ".");
                }
                yield s;
            }
            case INTEGER -> {
                BigDecimal number = toNumber(value);
                if (number.stripTrailingZeros().scale() > 0) {
                    throw new IllegalArgumentException("Oczekiwano liczby całkowitej.");
                }
                checkRange(def, number);
                yield number.longValueExact();
            }
            case DECIMAL -> {
                BigDecimal number = toNumber(value);
                checkRange(def, number);
                yield number;
            }
        };
    }

    private static BigDecimal toNumber(Object value) {
        return switch (value) {
            case BigDecimal d -> d;
            case BigInteger i -> new BigDecimal(i);
            case Integer i -> BigDecimal.valueOf(i);
            case Long l -> BigDecimal.valueOf(l);
            case Short s -> BigDecimal.valueOf(s);
            case Double d when Double.isFinite(d) -> BigDecimal.valueOf(d);
            case Float f when Float.isFinite(f) -> BigDecimal.valueOf(f);
            default -> throw new IllegalArgumentException("Oczekiwano liczby.");
        };
    }

    private static void checkRange(AttributeDefinition def, BigDecimal number) {
        if (def.min() != null && number.compareTo(def.min()) < 0) {
            throw new IllegalArgumentException("Wartość mniejsza niż minimum " + def.min() + ".");
        }
        if (def.max() != null && number.compareTo(def.max()) > 0) {
            throw new IllegalArgumentException("Wartość większa niż maksimum " + def.max() + ".");
        }
    }

    private static Map<String, String> error(String attribute, String code, String message) {
        return Map.of("attribute", attribute, "code", code, "message", message);
    }
}
