package pl.rbs.reservations.resourcetype.application;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.resourcetype.application.ResourceTypeService.ResourceTypeCommand;
import pl.rbs.reservations.resourcetype.domain.AttributeDefinition;
import pl.rbs.reservations.resourcetype.domain.AttributeSchemaValidator;
import pl.rbs.reservations.resourcetype.domain.AttributeType;
import pl.rbs.reservations.resourcetype.domain.ResourceType;
import pl.rbs.reservations.resourcetype.infrastructure.ResourceTypeRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ResourceTypeServiceTest {

    private final ResourceTypeRepository repository = mock(ResourceTypeRepository.class);
    private final ResourceTypeUsage usage = mock(ResourceTypeUsage.class);
    private final ResourceTypeService service =
            new ResourceTypeService(repository, new AttributeSchemaValidator(), usage);

    private final ResourceTypeCommand roomCommand = new ResourceTypeCommand("ROOM", "Sala", null, List.of(
            AttributeDefinition.of("seats", AttributeType.INTEGER, true),
            AttributeDefinition.of("projector", AttributeType.BOOLEAN, false)));

    @Test
    void createsTypeWithSchema() {
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ResourceType type = service.create(roomCommand);

        assertThat(type.getCode()).isEqualTo("ROOM");
        assertThat(type.getAttributeSchema()).extracting(AttributeDefinition::key)
                .containsExactly("seats", "projector");
        assertThat(type.attribute("seats")).isPresent();
    }

    @Test
    void duplicateCodeIsConflict() {
        when(repository.existsByCode("ROOM")).thenReturn(true);

        assertThatThrownBy(() -> service.create(roomCommand))
                .extracting("code").isEqualTo("RESOURCE_TYPE_CODE_TAKEN");
    }

    @Test
    void invalidSchemaIsRejectedBeforeSave() {
        ResourceTypeCommand invalid = new ResourceTypeCommand("CAR", "Auto", null,
                List.of(AttributeDefinition.of("fuel", AttributeType.ENUM, false)));

        assertThatThrownBy(() -> service.create(invalid)).isInstanceOf(ApiException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void updateChecksCompatibilityWithExistingResources() {
        UUID id = UUID.randomUUID();
        ResourceType existing = new ResourceType("ROOM", "Sala", null, List.of());
        when(repository.findById(id)).thenReturn(Optional.of(existing));
        doThrow(ApiException.conflict("RESOURCE_TYPE_IN_USE", "x"))
                .when(usage).verifySchemaCompatible(any(), any());

        assertThatThrownBy(() -> service.update(id, roomCommand)).extracting("code").isEqualTo("RESOURCE_TYPE_IN_USE");
        assertThat(existing.getAttributeSchema()).isEmpty();
    }

    @Test
    void updateReplacesSchema() {
        UUID id = UUID.randomUUID();
        ResourceType existing = new ResourceType("ROOM", "Sala", null, List.of());
        when(repository.findById(id)).thenReturn(Optional.of(existing));

        ResourceType updated = service.update(id, roomCommand);

        assertThat(updated.getAttributeSchema()).hasSize(2);
    }

    @Test
    void typeInUseCannotBeDeleted() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.of(new ResourceType("ROOM", "Sala", null, List.of())));
        when(usage.isInUse(id)).thenReturn(true);

        assertThatThrownBy(() -> service.delete(id)).extracting("code").isEqualTo("RESOURCE_TYPE_IN_USE");
        verify(repository, never()).delete(any());
    }

    @Test
    void missingTypeIsNotFound() {
        when(repository.findById(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(UUID.randomUUID()))
                .extracting("code").isEqualTo("RESOURCE_TYPE_NOT_FOUND");
    }
}
