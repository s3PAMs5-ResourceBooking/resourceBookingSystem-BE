package pl.rbs.reservations.resourcetype.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.resourcetype.api.ResourceTypeDtos.ResourceTypeRequest;
import pl.rbs.reservations.resourcetype.api.ResourceTypeDtos.ResourceTypeResponse;
import pl.rbs.reservations.resourcetype.application.ResourceTypeService;

import java.net.URI;
import java.util.UUID;

@Tag(name = "Administracja — typy zasobów")
@RestController
@RequestMapping("/api/admin/resource-types")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminResourceTypeController {

    private final ResourceTypeService service;

    @Operation(summary = "Utworzenie typu zasobu ze schematem cech")
    @PostMapping
    public ResponseEntity<ResourceTypeResponse> create(@Valid @RequestBody ResourceTypeRequest request) {
        ResourceTypeResponse body = ResourceTypeResponse.from(service.create(request.toCommand()));
        return ResponseEntity.created(URI.create("/api/resource-types/" + body.id())).body(body);
    }

    @Operation(summary = "Zmiana typu zasobu (schemat musi pozostać zgodny z istniejącymi zasobami)")
    @PutMapping("/{id}")
    public ResourceTypeResponse update(@PathVariable UUID id, @Valid @RequestBody ResourceTypeRequest request) {
        return ResourceTypeResponse.from(service.update(id, request.toCommand()));
    }

    @Operation(summary = "Usunięcie nieużywanego typu zasobu")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }
}
