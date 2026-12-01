package pl.rbs.reservations.resource.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import pl.rbs.reservations.resource.application.ResourceCommand;
import pl.rbs.reservations.resource.domain.AvailabilityWindow;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.domain.ResourcePhoto;

import java.time.Instant;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ResourceDtos {

    private ResourceDtos() {
    }

    public record AvailabilityWindowDto(@Min(1) @Max(7) int dayOfWeek, @NotNull LocalTime startTime,
                                        @NotNull LocalTime endTime) {

        AvailabilityWindow toDomain() {
            return new AvailabilityWindow(dayOfWeek, startTime, endTime);
        }

        static AvailabilityWindowDto from(AvailabilityWindow window) {
            return new AvailabilityWindowDto(window.dayOfWeek(), window.startTime(), window.endTime());
        }
    }

    public record ResourceRequest(
            @NotNull UUID typeId,
            @NotBlank @Size(max = 150) String name,
            @Size(max = 4000) String description,
            @Size(max = 200) String location,
            Map<String, Object> attributes,
            boolean requiresApproval,
            boolean checkInRequired,
            @Positive Integer maxDurationMin,
            @PositiveOrZero Integer minAdvanceMin,
            List<@Valid AvailabilityWindowDto> availabilityWindows,
            Set<@NotBlank String> allowedGroups,
            Integer version) {

        public ResourceCommand toCommand() {
            List<AvailabilityWindow> windows = availabilityWindows == null ? List.of()
                    : availabilityWindows.stream().map(AvailabilityWindowDto::toDomain).toList();
            return new ResourceCommand(typeId, name, description, location, attributes, requiresApproval,
                    checkInRequired, maxDurationMin, minAdvanceMin, windows, allowedGroups, version);
        }
    }

    public record TypeSummary(UUID id, String code, String name) {
    }

    public record PhotoDto(UUID id, String url, String contentType, String originalFilename) {
    }

    public record ResourceResponse(UUID id, TypeSummary type, String name, String description, String location,
                                   Map<String, Object> attributes, boolean requiresApproval, boolean checkInRequired,
                                   Integer maxDurationMin, Integer minAdvanceMin, boolean active,
                                   List<AvailabilityWindowDto> availabilityWindows, Set<String> allowedGroups,
                                   List<PhotoDto> photos, int version, Instant createdAt) {

        public static ResourceResponse from(Resource resource) {
            List<AvailabilityWindowDto> windows = resource.getAvailabilityWindows().stream()
                    .sorted(Comparator.comparingInt(AvailabilityWindow::dayOfWeek)
                            .thenComparing(AvailabilityWindow::startTime))
                    .map(AvailabilityWindowDto::from)
                    .toList();
            List<PhotoDto> photos = resource.getPhotos().stream()
                    .map(photo -> toPhoto(resource.getId(), photo))
                    .toList();
            return new ResourceResponse(resource.getId(),
                    new TypeSummary(resource.getType().getId(), resource.getType().getCode(),
                            resource.getType().getName()),
                    resource.getName(), resource.getDescription(), resource.getLocation(),
                    Map.copyOf(resource.getAttributes()), resource.isRequiresApproval(), resource.isCheckInRequired(),
                    resource.getMaxDurationMin(),
                    resource.getMinAdvanceMin(), resource.isActive(), windows, Set.copyOf(resource.getAllowedGroups()),
                    photos, resource.getVersion(), resource.getCreatedAt());
        }

        static PhotoDto toPhoto(UUID resourceId, ResourcePhoto photo) {
            return new PhotoDto(photo.getId(), "/api/resources/" + resourceId + "/photos/" + photo.getId(),
                    photo.getContentType(), photo.getOriginalFilename());
        }
    }
}
