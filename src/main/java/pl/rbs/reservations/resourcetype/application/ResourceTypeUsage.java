package pl.rbs.reservations.resourcetype.application;

import pl.rbs.reservations.resourcetype.domain.AttributeDefinition;

import java.util.List;
import java.util.UUID;

/**
 * Port do modułu zasobów: moduł typów nie zna encji {@code Resource}, a musi wiedzieć,
 * czy typ jest używany i czy nowy schemat nie unieważni cech istniejących zasobów.
 */
public interface ResourceTypeUsage {

    boolean isInUse(UUID typeId);

    /**
     * Rzuca wyjątek, jeśli któryś zasób danego typu nie spełnia nowego schematu.
     */
    void verifySchemaCompatible(UUID typeId, List<AttributeDefinition> newSchema);
}
