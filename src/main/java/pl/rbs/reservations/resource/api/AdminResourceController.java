package pl.rbs.reservations.resource.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import pl.rbs.reservations.common.PageResponse;
import pl.rbs.reservations.common.Paging;
import pl.rbs.reservations.resource.api.ResourceDtos.PhotoDto;
import pl.rbs.reservations.resource.api.ResourceDtos.ResourceRequest;
import pl.rbs.reservations.resource.api.ResourceDtos.ResourceResponse;
import pl.rbs.reservations.resource.application.AttributeFilter;
import pl.rbs.reservations.resource.application.ResourceSearchCriteria;
import pl.rbs.reservations.resource.application.ResourceService;
import pl.rbs.reservations.resource.domain.ResourcePhoto;
import pl.rbs.reservations.security.CurrentUserProvider;

import java.net.URI;
import java.util.Map;
import java.util.UUID;

@Tag(name = "Administracja — zasoby")
@RestController
@RequestMapping("/api/admin/resources")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminResourceController {

    private final ResourceService service;
    private final CurrentUserProvider currentUserProvider;

    @Operation(summary = "Wszystkie zasoby, również nieaktywne")
    @GetMapping
    public PageResponse<ResourceResponse> list(
            @RequestParam(required = false) UUID typeId,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @Parameter(hidden = true) @RequestParam Map<String, String> allParams) {
        ResourceSearchCriteria criteria = new ResourceSearchCriteria(typeId, location, q,
                AttributeFilter.fromParams(allParams), null, true);
        return PageResponse.of(service.search(criteria, Paging.page(page), Paging.size(size)), ResourceResponse::from);
    }

    @Operation(summary = "Szczegóły zasobu (również nieaktywnego)")
    @GetMapping("/{id}")
    public ResourceResponse get(@PathVariable UUID id) {
        return ResourceResponse.from(service.get(id, true));
    }

    @Operation(summary = "Utworzenie zasobu — cechy walidowane schematem typu")
    @PostMapping
    public ResponseEntity<ResourceResponse> create(@Valid @RequestBody ResourceRequest request) {
        ResourceResponse body = ResourceResponse.from(service.create(request.toCommand()));
        return ResponseEntity.created(URI.create("/api/resources/" + body.id())).body(body);
    }

    @Operation(summary = "Edycja zasobu (pole version chroni przed nadpisaniem cudzych zmian)")
    @PutMapping("/{id}")
    public ResourceResponse update(@PathVariable UUID id, @Valid @RequestBody ResourceRequest request) {
        return ResourceResponse.from(service.update(id, request.toCommand()));
    }

    @Operation(summary = "Wycofanie zasobu z rezerwacji — anuluje przyszłe rezerwacje i wpisy listy oczekujących "
            + "(z powiadomieniem właścicieli); historia zostaje")
    @DeleteMapping("/{id}")
    public ResourceResponse deactivate(@PathVariable UUID id) {
        return ResourceResponse.from(service.deactivate(id, currentUserProvider.require().id()));
    }

    @Operation(summary = "Przywrócenie zasobu do rezerwacji")
    @PostMapping("/{id}/activate")
    public ResourceResponse activate(@PathVariable UUID id) {
        return ResourceResponse.from(service.activate(id));
    }

    @Operation(summary = "Dodanie zdjęcia (JPEG, PNG, WebP; maks. 5 MB)")
    @PostMapping(path = "/{id}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public PhotoDto addPhoto(@PathVariable UUID id, @RequestPart("file") MultipartFile file) {
        ResourcePhoto photo = service.addPhoto(id, file.getContentType(), file.getOriginalFilename(), file.getSize(),
                file::getInputStream);
        return ResourceResponse.toPhoto(id, photo);
    }

    @Operation(summary = "Usunięcie zdjęcia")
    @DeleteMapping("/{id}/photos/{photoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePhoto(@PathVariable UUID id, @PathVariable UUID photoId) {
        service.deletePhoto(id, photoId);
    }
}
