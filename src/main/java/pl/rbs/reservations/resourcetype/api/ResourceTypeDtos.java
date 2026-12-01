package pl.rbs.reservations.resourcetype.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import pl.rbs.reservations.resourcetype.application.ResourceTypeService.ResourceTypeCommand;
import pl.rbs.reservations.resourcetype.domain.AttributeDefinition;
import pl.rbs.reservations.resourcetype.domain.ResourceType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ResourceTypeDtos {

    private ResourceTypeDtos() {
    }

    public record ResourceTypeRequest(
            @NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]{1,31}",
                    message = "kod: wielkie litery, cyfry i _, np. ROOM") String code,
            @NotBlank @Size(max = 100) String name,
            @Size(max = 2000) String description,
            List<AttributeDefinition> attributes) {

        public ResourceTypeCommand toCommand() {
            return new ResourceTypeCommand(code, name, description, attributes);
        }
    }

    public record ResourceTypeResponse(UUID id, String code, String name, String description,
                                       List<AttributeDefinition> attributes, Instant createdAt) {

        public static ResourceTypeResponse from(ResourceType type) {
            return new ResourceTypeResponse(type.getId(), type.getCode(), type.getName(), type.getDescription(),
                    List.copyOf(type.getAttributeSchema()), type.getCreatedAt());
        }
    }
}
