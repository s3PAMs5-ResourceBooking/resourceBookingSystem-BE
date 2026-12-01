package pl.rbs.reservations.resourcetype.application;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.rbs.reservations.audit.Audited;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.resourcetype.domain.AttributeDefinition;
import pl.rbs.reservations.resourcetype.domain.AttributeSchemaValidator;
import pl.rbs.reservations.resourcetype.domain.ResourceType;
import pl.rbs.reservations.resourcetype.infrastructure.ResourceTypeRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ResourceTypeService {

    private final ResourceTypeRepository repository;
    private final AttributeSchemaValidator schemaValidator;
    private final ResourceTypeUsage usage;

    @Transactional(readOnly = true)
    public List<ResourceType> list() {
        return repository.findAllByOrderByNameAsc();
    }

    @Transactional(readOnly = true)
    public ResourceType get(UUID id) {
        return repository.findById(id).orElseThrow(() -> notFound(id));
    }

    @Audited(action = "RESOURCE_TYPE_CREATED", entityType = "RESOURCE_TYPE")
    @Transactional
    public ResourceType create(ResourceTypeCommand command) {
        schemaValidator.validate(command.attributes());
        if (repository.existsByCode(command.code())) {
            throw ApiException.conflict(ErrorCodes.RESOURCE_TYPE_CODE_TAKEN,
                    "Typ zasobu o kodzie " + command.code() + " już istnieje.");
        }
        return repository.save(new ResourceType(command.code(), command.name(), command.description(),
                command.attributes()));
    }

    @Audited(action = "RESOURCE_TYPE_UPDATED", entityType = "RESOURCE_TYPE")
    @Transactional
    public ResourceType update(UUID id, ResourceTypeCommand command) {
        ResourceType type = get(id);
        schemaValidator.validate(command.attributes());
        if (repository.existsByCodeAndIdNot(command.code(), id)) {
            throw ApiException.conflict(ErrorCodes.RESOURCE_TYPE_CODE_TAKEN,
                    "Typ zasobu o kodzie " + command.code() + " już istnieje.");
        }
        usage.verifySchemaCompatible(id, command.attributes());
        type.setCode(command.code());
        type.setName(command.name());
        type.setDescription(command.description());
        type.setAttributeSchema(new ArrayList<>(command.attributes()));
        return type;
    }

    @Audited(action = "RESOURCE_TYPE_DELETED", entityType = "RESOURCE_TYPE")
    @Transactional
    public void delete(UUID id) {
        ResourceType type = get(id);
        if (usage.isInUse(id)) {
            throw ApiException.conflict(ErrorCodes.RESOURCE_TYPE_IN_USE,
                    "Nie można usunąć typu, do którego przypisane są zasoby.");
        }
        repository.delete(type);
    }

    private static ApiException notFound(UUID id) {
        return ApiException.notFound(ErrorCodes.RESOURCE_TYPE_NOT_FOUND, "Nie znaleziono typu zasobu " + id + ".");
    }

    public record ResourceTypeCommand(String code, String name, String description,
                                      List<AttributeDefinition> attributes) {
        public ResourceTypeCommand {
            attributes = attributes == null ? List.of() : List.copyOf(attributes);
        }
    }
}
