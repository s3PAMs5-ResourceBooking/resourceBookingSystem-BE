package pl.rbs.reservations.resource.application;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.resourcetype.application.ResourceTypeUsage;
import pl.rbs.reservations.resourcetype.domain.AttributeDefinition;
import pl.rbs.reservations.resourcetype.domain.AttributeValidator;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class ResourceTypeUsageAdapter implements ResourceTypeUsage {

    private final ResourceRepository repository;
    private final AttributeValidator attributeValidator;

    @Override
    public boolean isInUse(UUID typeId) {
        return repository.existsByTypeId(typeId);
    }

    @Override
    public void verifySchemaCompatible(UUID typeId, List<AttributeDefinition> newSchema) {
        List<String> incompatible = new ArrayList<>();
        for (Resource resource : repository.findAllByTypeId(typeId)) {
            try {
                attributeValidator.validate(resource.getAttributes(), newSchema);
            } catch (ApiException ex) {
                incompatible.add(resource.getName());
            }
        }
        if (!incompatible.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.RESOURCE_TYPE_IN_USE, "Schemat niezgodny z zasobami",
                    "Nowy schemat unieważniłby cechy istniejących zasobów. Najpierw popraw ich wartości.",
                    Map.of("resources", incompatible));
        }
    }
}
