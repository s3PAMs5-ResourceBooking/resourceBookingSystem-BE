package pl.rbs.reservations.resource.application;

import pl.rbs.reservations.resource.domain.AvailabilityWindow;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dane zasobu podawane przez administratora przy tworzeniu i edycji.
 *
 * @param expectedVersion wersja znana klientowi (edycja); {@code null} pomija kontrolę równoległej zmiany
 */
public record ResourceCommand(UUID typeId, String name, String description, String location,
                              Map<String, Object> attributes, boolean requiresApproval, boolean checkInRequired,
                              Integer maxDurationMin,
                              Integer minAdvanceMin, List<AvailabilityWindow> availabilityWindows,
                              Set<String> allowedGroups, Integer expectedVersion) {

    public ResourceCommand {
        attributes = attributes == null ? Map.of() : attributes;
        availabilityWindows = availabilityWindows == null ? List.of() : List.copyOf(availabilityWindows);
        allowedGroups = allowedGroups == null ? Set.of() : Set.copyOf(allowedGroups);
    }
}
