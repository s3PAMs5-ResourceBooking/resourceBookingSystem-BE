package pl.rbs.reservations.resourcetype.domain;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Sprawdza poprawność samego schematu cech definiowanego przez administratora.
 */
@Component
public class AttributeSchemaValidator {

    /** Klucz trafia do parametrów wyszukiwania {@code attr.<klucz>}, więc bez kropek i spacji. */
    static final Pattern KEY_PATTERN = Pattern.compile("[a-zA-Z][a-zA-Z0-9_]{0,49}");

    public void validate(List<AttributeDefinition> schema) {
        List<String> errors = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (AttributeDefinition def : schema) {
            String key = def.key();
            if (key == null || !KEY_PATTERN.matcher(key).matches()) {
                errors.add("Niepoprawny klucz cechy: '" + key + "' (litery, cyfry i _, zaczyna się od litery).");
                continue;
            }
            if (!keys.add(key)) {
                errors.add("Zduplikowany klucz cechy: " + key);
            }
            if (def.type() == null) {
                errors.add("Cecha " + key + " nie ma określonego typu.");
                continue;
            }
            if (def.type() == AttributeType.ENUM) {
                if (def.allowedValues().isEmpty()) {
                    errors.add("Cecha " + key + " typu ENUM wymaga listy allowedValues.");
                } else if (new HashSet<>(def.allowedValues()).size() != def.allowedValues().size()) {
                    errors.add("Cecha " + key + " ma zduplikowane wartości allowedValues.");
                }
            } else if (!def.allowedValues().isEmpty()) {
                errors.add("allowedValues dotyczy wyłącznie typu ENUM (cecha " + key + ").");
            }
            if ((def.min() != null || def.max() != null) && !def.type().isNumeric()) {
                errors.add("min/max dotyczą wyłącznie typów liczbowych (cecha " + key + ").");
            }
            if (def.min() != null && def.max() != null && def.min().compareTo(def.max()) > 0) {
                errors.add("Cecha " + key + ": min jest większe niż max.");
            }
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCodes.INVALID_ATTRIBUTE_SCHEMA,
                    "Niepoprawny schemat cech", String.join(" ", errors), Map.of("errors", errors));
        }
    }
}
