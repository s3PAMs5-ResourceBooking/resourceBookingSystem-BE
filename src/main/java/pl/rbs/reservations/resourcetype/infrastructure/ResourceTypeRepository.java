package pl.rbs.reservations.resourcetype.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import pl.rbs.reservations.resourcetype.domain.ResourceType;

import java.util.List;
import java.util.UUID;

public interface ResourceTypeRepository extends JpaRepository<ResourceType, UUID> {

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, UUID id);

    List<ResourceType> findAllByOrderByNameAsc();
}
