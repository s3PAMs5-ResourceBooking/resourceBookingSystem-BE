package pl.rbs.reservations.resourcetype.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.resourcetype.api.ResourceTypeDtos.ResourceTypeResponse;
import pl.rbs.reservations.resourcetype.application.ResourceTypeService;

import java.util.List;
import java.util.UUID;

@Tag(name = "Typy zasobów")
@RestController
@RequestMapping("/api/resource-types")
@RequiredArgsConstructor
public class ResourceTypeController {

    private final ResourceTypeService service;

    @Operation(summary = "Lista typów zasobów wraz ze schematem cech")
    @GetMapping
    public List<ResourceTypeResponse> list() {
        return service.list().stream().map(ResourceTypeResponse::from).toList();
    }

    @Operation(summary = "Szczegóły typu zasobu")
    @GetMapping("/{id}")
    public ResourceTypeResponse get(@PathVariable UUID id) {
        return ResourceTypeResponse.from(service.get(id));
    }
}
