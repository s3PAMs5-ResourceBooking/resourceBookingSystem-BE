package pl.rbs.reservations.resource.application;

import pl.rbs.reservations.common.TimeRange;

import java.util.List;
import java.util.UUID;

/**
 * Kryteria wyszukiwania zasobów.
 *
 * @param freeIn          jeśli podany — tylko zasoby bez aktywnej rezerwacji (PENDING/APPROVED) w przedziale
 * @param includeInactive widok administratora
 */
public record ResourceSearchCriteria(UUID typeId, String location, String query, List<AttributeFilter> attributes,
                                     TimeRange freeIn, boolean includeInactive) {

    public ResourceSearchCriteria {
        attributes = attributes == null ? List.of() : List.copyOf(attributes);
    }
}
