package pl.rbs.reservations.resource.application;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.resourcetype.domain.AttributeDefinition;
import pl.rbs.reservations.resourcetype.domain.AttributeType;
import pl.rbs.reservations.resourcetype.domain.AttributeValidator;
import pl.rbs.reservations.testsupport.Fixtures;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ResourceTypeUsageAdapterTest {

    private final ResourceRepository repository = mock(ResourceRepository.class);
    private final ResourceTypeUsageAdapter adapter = new ResourceTypeUsageAdapter(repository, new AttributeValidator());

    @Test
    void schemaChangeBreakingExistingValuesIsRejected() {
        UUID typeId = UUID.randomUUID();
        Resource room = Fixtures.room("Sala 101");
        room.replaceAttributes(Map.of("seats", 30L));
        when(repository.findAllByTypeId(typeId)).thenReturn(List.of(room));

        List<AttributeDefinition> newSchema = List.of(AttributeDefinition.of("seats", AttributeType.BOOLEAN, true));

        assertThatThrownBy(() -> adapter.verifySchemaCompatible(typeId, newSchema))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getProperties())
                        .containsEntry("resources", List.of("Sala 101")));
    }

    @Test
    void addingOptionalAttributeIsCompatible() {
        UUID typeId = UUID.randomUUID();
        Resource room = Fixtures.room("Sala 101");
        room.replaceAttributes(Map.of("seats", 30L));
        when(repository.findAllByTypeId(typeId)).thenReturn(List.of(room));

        assertThatCode(() -> adapter.verifySchemaCompatible(typeId, List.of(
                AttributeDefinition.of("seats", AttributeType.INTEGER, true),
                AttributeDefinition.of("projector", AttributeType.BOOLEAN, false))))
                .doesNotThrowAnyException();
    }
}
