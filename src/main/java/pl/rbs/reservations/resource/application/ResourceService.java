package pl.rbs.reservations.resource.application;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.rbs.reservations.audit.Audited;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.common.PageResponse;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.config.AppProperties;
import pl.rbs.reservations.resource.domain.AvailabilityWindow;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.domain.ResourceDeactivated;
import pl.rbs.reservations.resource.domain.ResourcePhoto;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.resource.infrastructure.ResourceSearchRepository;
import pl.rbs.reservations.resourcetype.domain.AttributeValidator;
import pl.rbs.reservations.resourcetype.domain.ResourceType;
import pl.rbs.reservations.resourcetype.infrastructure.ResourceTypeRepository;
import pl.rbs.reservations.security.CurrentUser;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ResourceService {

    static final Map<String, String> ALLOWED_PHOTO_TYPES = Map.of(
            "image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

    private final ResourceRepository repository;
    private final ResourceSearchRepository searchRepository;
    private final ResourceTypeRepository typeRepository;
    private final AttributeValidator attributeValidator;
    private final PhotoStorage photoStorage;
    private final AppProperties properties;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    @Audited(action = "RESOURCE_CREATED", entityType = "RESOURCE")
    @Transactional
    public Resource create(ResourceCommand command) {
        ResourceType type = type(command.typeId());
        Resource resource = new Resource(type, command.name());
        apply(resource, type, command);
        return repository.save(resource);
    }

    @Audited(action = "RESOURCE_UPDATED", entityType = "RESOURCE")
    @Transactional
    public Resource update(UUID id, ResourceCommand command) {
        Resource resource = get(id, true);
        if (command.expectedVersion() != null && command.expectedVersion() != resource.getVersion()) {
            throw ApiException.conflict(ErrorCodes.CONCURRENT_MODIFICATION,
                    "Zasób został w międzyczasie zmieniony. Odśwież dane i spróbuj ponownie.");
        }
        ResourceType type = type(command.typeId());
        resource.setType(type);
        apply(resource, type, command);
        return resource;
    }

    /**
     * Wycofanie zasobu. W tej samej transakcji (zdarzenie {@link ResourceDeactivated}) anulowane są
     * przyszłe rezerwacje i wpisy listy oczekujących, a ich właściciele dostają powiadomienia.
     */
    @Audited(action = "RESOURCE_DEACTIVATED", entityType = "RESOURCE")
    @Transactional
    public Resource deactivate(UUID id, UUID adminId) {
        Resource resource = get(id, true);
        if (resource.isActive()) {
            resource.setActive(false);
            events.publishEvent(new ResourceDeactivated(resource.getId(), resource.getName(), adminId));
        }
        return resource;
    }

    @Audited(action = "RESOURCE_ACTIVATED", entityType = "RESOURCE")
    @Transactional
    public Resource activate(UUID id) {
        Resource resource = get(id, true);
        resource.setActive(true);
        return resource;
    }

    @Transactional(readOnly = true)
    public Resource get(UUID id, boolean includeInactive) {
        Resource resource = repository.findWithTypeById(id)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.RESOURCE_NOT_FOUND,
                        "Nie znaleziono zasobu " + id + "."));
        if (!resource.isActive() && !includeInactive) {
            throw ApiException.notFound(ErrorCodes.RESOURCE_NOT_FOUND, "Nie znaleziono zasobu " + id + ".");
        }
        resource.getPhotos().size(); // inicjalizacja przed zamknięciem transakcji (open-in-view wyłączone)
        return resource;
    }

    @Transactional(readOnly = true)
    public Page<Resource> search(ResourceSearchCriteria criteria, int page, int size) {
        ResourceSearchSql sql = ResourceSearchSql.build(criteria);
        long total = searchRepository.count(sql);
        List<UUID> ids = searchRepository.findIds(sql, size, (long) page * size);
        return new PageImpl<>(load(ids), PageRequest.of(page, size), total);
    }

    /**
     * Wolne zasoby w przedziale: bez kolidującej rezerwacji (SQL), a dodatkowo mieszczące się
     * w oknach dostępności i politykach zasobu oraz dostępne dla grup użytkownika.
     */
    @Transactional(readOnly = true)
    public PageResponse<Resource> findAvailable(ResourceSearchCriteria criteria, CurrentUser user, int page,
                                                int size) {
        TimeRange range = criteria.freeIn();
        List<UUID> ids = searchRepository.findAllIds(ResourceSearchSql.build(criteria));
        Instant now = clock.instant();
        List<Resource> bookable = load(ids).stream()
                .filter(resource -> isBookable(resource, range, user, now))
                .toList();
        return PageResponse.of(bookable, page, size);
    }

    boolean isBookable(Resource resource, TimeRange range, CurrentUser user, Instant now) {
        if (!resource.isWithinAvailability(range, properties.timeZone())) {
            return false;
        }
        if (!user.isAdmin() && !resource.isAccessibleFor(user.groups())) {
            return false;
        }
        Duration maxDuration = resource.maxDuration();
        if (maxDuration != null && range.duration().compareTo(maxDuration) > 0) {
            return false;
        }
        Duration minAdvance = resource.minAdvance();
        return minAdvance == null || !range.start().isBefore(now.plus(minAdvance));
    }

    @Audited(action = "RESOURCE_PHOTO_ADDED", entityType = "RESOURCE")
    @Transactional
    public ResourcePhoto addPhoto(UUID resourceId, String contentType, String originalFilename, long size,
                                  InputStreamSupplier content) {
        String extension = contentType == null ? null : ALLOWED_PHOTO_TYPES.get(contentType);
        if (extension == null) {
            throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    ErrorCodes.UNSUPPORTED_MEDIA_TYPE, "Nieobsługiwany format",
                    "Dozwolone formaty zdjęć: JPEG, PNG, WebP.");
        }
        Resource resource = get(resourceId, true);
        String path;
        try (InputStream in = content.open()) {
            path = photoStorage.store(resourceId, extension, in);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return resource.addPhoto(path, contentType, originalFilename, size);
    }

    @Audited(action = "RESOURCE_PHOTO_DELETED", entityType = "RESOURCE")
    @Transactional
    public void deletePhoto(UUID resourceId, UUID photoId) {
        Resource resource = get(resourceId, true);
        ResourcePhoto photo = photo(resource, photoId);
        resource.getPhotos().remove(photo);
        photoStorage.delete(photo.getStoragePath());
    }

    @Transactional(readOnly = true)
    public PhotoContent loadPhoto(UUID resourceId, UUID photoId) {
        ResourcePhoto photo = photo(get(resourceId, false), photoId);
        return new PhotoContent(photoStorage.read(photo.getStoragePath()), photo.getContentType(),
                photo.getOriginalFilename());
    }

    private void apply(Resource resource, ResourceType type, ResourceCommand command) {
        validateWindows(command.availabilityWindows());
        validateGroups(command);
        resource.setName(command.name());
        resource.setDescription(command.description());
        resource.setLocation(command.location());
        resource.replaceAttributes(attributeValidator.validate(command.attributes(), type.getAttributeSchema()));
        resource.setRequiresApproval(command.requiresApproval());
        resource.setCheckInRequired(command.checkInRequired());
        resource.setMaxDurationMin(command.maxDurationMin());
        resource.setMinAdvanceMin(command.minAdvanceMin());
        resource.replaceAvailabilityWindows(command.availabilityWindows());
        resource.replaceAllowedGroups(command.allowedGroups());
    }

    static void validateWindows(List<AvailabilityWindow> windows) {
        for (AvailabilityWindow window : windows) {
            if (window.dayOfWeek() < 1 || window.dayOfWeek() > 7 || window.startTime() == null
                    || window.endTime() == null || !window.startTime().isBefore(window.endTime())) {
                throw ApiException.unprocessable(ErrorCodes.INVALID_AVAILABILITY_WINDOW,
                        "Okno dostępności wymaga dnia 1-7 oraz godziny początku wcześniejszej niż koniec.");
            }
        }
        for (int i = 0; i < windows.size(); i++) {
            for (int j = i + 1; j < windows.size(); j++) {
                if (windows.get(i).overlaps(windows.get(j))) {
                    throw ApiException.unprocessable(ErrorCodes.INVALID_AVAILABILITY_WINDOW,
                            "Okna dostępności tego samego dnia nie mogą się nakładać.");
                }
            }
        }
    }

    private static void validateGroups(ResourceCommand command) {
        if (command.allowedGroups().stream().anyMatch(group -> group == null || !group.startsWith("/"))) {
            throw ApiException.badRequest(ErrorCodes.VALIDATION_ERROR,
                    "Grupy uprawnione podaje się jako ścieżki Keycloak, np. /pracownicy.");
        }
    }

    private ResourceType type(UUID typeId) {
        if (typeId == null) {
            throw ApiException.badRequest(ErrorCodes.VALIDATION_ERROR, "Typ zasobu jest wymagany.");
        }
        return typeRepository.findById(typeId).orElseThrow(() -> ApiException.notFound(
                ErrorCodes.RESOURCE_TYPE_NOT_FOUND, "Nie znaleziono typu zasobu " + typeId + "."));
    }

    private static ResourcePhoto photo(Resource resource, UUID photoId) {
        return resource.getPhotos().stream().filter(p -> p.getId().equals(photoId)).findFirst()
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.PHOTO_NOT_FOUND,
                        "Nie znaleziono zdjęcia " + photoId + "."));
    }

    /** Ładuje encje z zachowaniem kolejności identyfikatorów z wyszukiwarki. */
    private List<Resource> load(List<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<UUID, Resource> byId = repository.findAllWithTypeByIdIn(ids).stream()
                .collect(Collectors.toMap(Resource::getId, Function.identity()));
        List<Resource> ordered = ids.stream().map(byId::get).filter(Objects::nonNull).toList();
        ordered.forEach(resource -> resource.getPhotos().size());
        return ordered;
    }

    @FunctionalInterface
    public interface InputStreamSupplier {
        InputStream open() throws IOException;
    }

    public record PhotoContent(byte[] bytes, String contentType, String filename) {
    }
}
