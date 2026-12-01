package pl.rbs.reservations.resource.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.common.PageResponse;
import pl.rbs.reservations.common.Paging;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.resource.api.ResourceDtos.ResourceResponse;
import pl.rbs.reservations.resource.application.AttributeFilter;
import pl.rbs.reservations.resource.application.ResourceSearchCriteria;
import pl.rbs.reservations.resource.application.ResourceService;
import pl.rbs.reservations.resource.application.ResourceService.PhotoContent;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.security.CurrentUserProvider;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

@Tag(name = "Zasoby")
@RestController
@RequestMapping("/api/resources")
@RequiredArgsConstructor
public class ResourceController {

    private final ResourceService service;
    private final CurrentUserProvider currentUserProvider;

    @Operation(summary = "Katalog zasobów z filtrami (typeId, location, q, attr.<klucz>[.op]=wartość)")
    @GetMapping
    public PageResponse<ResourceResponse> list(
            @RequestParam(required = false) UUID typeId,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @Parameter(hidden = true) @RequestParam Map<String, String> allParams) {
        ResourceSearchCriteria criteria = new ResourceSearchCriteria(typeId, location, q,
                AttributeFilter.fromParams(allParams), null, false);
        return PageResponse.of(service.search(criteria, Paging.page(page), Paging.size(size)), ResourceResponse::from);
    }

    @Operation(summary = "Wolne zasoby w przedziale [from, to) — z uwzględnieniem okien, polityk i grup użytkownika")
    @GetMapping("/available")
    public PageResponse<ResourceResponse> available(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) UUID typeId,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @Parameter(hidden = true) @RequestParam Map<String, String> allParams) {
        ResourceSearchCriteria criteria = new ResourceSearchCriteria(typeId, location, q,
                AttributeFilter.fromParams(allParams), new TimeRange(from.toInstant(), to.toInstant()), false);
        PageResponse<Resource> result =
                service.findAvailable(criteria, currentUserProvider.require(), Paging.page(page), Paging.size(size));
        return new PageResponse<>(result.content().stream().map(ResourceResponse::from).toList(),
                result.page(), result.size(), result.totalElements(), result.totalPages());
    }

    @Operation(summary = "Szczegóły zasobu: cechy, okna dostępności, polityki i galeria")
    @GetMapping("/{id}")
    public ResourceResponse get(@PathVariable UUID id) {
        return ResourceResponse.from(service.get(id, false));
    }

    @Operation(summary = "Plik zdjęcia zasobu")
    @GetMapping("/{id}/photos/{photoId}")
    public ResponseEntity<byte[]> photo(@PathVariable UUID id, @PathVariable UUID photoId) {
        PhotoContent content = service.loadPhoto(id, photoId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic())
                .body(content.bytes());
    }
}
