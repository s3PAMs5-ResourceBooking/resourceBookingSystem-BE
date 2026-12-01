package pl.rbs.reservations.resourcetype.domain;

/**
 * Typy wartości cech dynamicznych zasobu.
 */
public enum AttributeType {
    STRING,
    INTEGER,
    DECIMAL,
    BOOLEAN,
    ENUM;

    public boolean isNumeric() {
        return this == INTEGER || this == DECIMAL;
    }
}
