package pl.rbs.reservations.resource.application;

import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Filtr po cesze dynamicznej z parametru zapytania, np. {@code attr.seats.gte=20}
 * lub {@code attr.projector=true}.
 */
public record AttributeFilter(String key, Operator operator, String value) {

    public static final String PREFIX = "attr.";
    private static final Pattern PARAM = Pattern.compile(
            "attr\\.([a-zA-Z][a-zA-Z0-9_]{0,49})(?:\\.(eq|ne|gt|gte|lt|lte|like))?");

    public enum Operator { EQ, NE, GT, GTE, LT, LTE, LIKE }

    public static List<AttributeFilter> fromParams(Map<String, String> params) {
        List<AttributeFilter> filters = new ArrayList<>();
        params.forEach((name, value) -> {
            if (!name.startsWith(PREFIX)) {
                return;
            }
            Matcher matcher = PARAM.matcher(name);
            if (!matcher.matches()) {
                throw ApiException.badRequest(ErrorCodes.INVALID_ATTRIBUTE_FILTER,
                        "Niepoprawny filtr cechy: " + name + " (format attr.<klucz>[.eq|ne|gt|gte|lt|lte|like]).");
            }
            Operator operator = matcher.group(2) == null
                    ? Operator.EQ
                    : Operator.valueOf(matcher.group(2).toUpperCase(Locale.ROOT));
            AttributeFilter filter = new AttributeFilter(matcher.group(1), operator, value);
            if (filter.isComparison() && filter.numericValue() == null) {
                throw ApiException.badRequest(ErrorCodes.INVALID_ATTRIBUTE_FILTER,
                        "Operator " + matcher.group(2) + " wymaga wartości liczbowej: " + name + "=" + value);
            }
            filters.add(filter);
        });
        return filters;
    }

    public boolean isComparison() {
        return operator == Operator.GT || operator == Operator.GTE || operator == Operator.LT
                || operator == Operator.LTE;
    }

    /**
     * Wartość w postaci JSON z odgadniętym typem: {@code true}/{@code false}, liczba albo tekst.
     */
    public String jsonValue() {
        if ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)) {
            return value.toLowerCase(Locale.ROOT);
        }
        BigDecimal number = numericValue();
        if (number != null) {
            return number.toPlainString();
        }
        return quote(value);
    }

    public BigDecimal numericValue() {
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException | NullPointerException ex) {
            return null;
        }
    }

    /** Fragment JSON {@code {"klucz": wartość}} dla operatora zawierania {@code @>}. */
    public String containmentJson() {
        return "{" + quote(key) + ":" + jsonValue() + "}";
    }

    static String quote(String text) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}
