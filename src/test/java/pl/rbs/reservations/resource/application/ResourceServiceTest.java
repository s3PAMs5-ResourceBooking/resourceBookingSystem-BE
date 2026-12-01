package pl.rbs.reservations.resource.application;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.PageResponse;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.resource.domain.AvailabilityWindow;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.domain.ResourceDeactivated;
import pl.rbs.reservations.resource.domain.ResourcePhoto;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.resource.infrastructure.ResourceSearchRepository;
import pl.rbs.reservations.resourcetype.domain.AttributeValidator;
import pl.rbs.reservations.resourcetype.domain.ResourceType;
import pl.rbs.reservations.resourcetype.infrastructure.ResourceTypeRepository;
import pl.rbs.reservations.testsupport.Fixtures;

import java.io.ByteArrayInputStream;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class ResourceServiceTest {

    private final ResourceRepository repository = mock(ResourceRepository.class);
    private final ResourceSearchRepository searchRepository = mock(ResourceSearchRepository.class);
    private final ResourceTypeRepository typeRepository = mock(ResourceTypeRepository.class);
    private final PhotoStorage photoStorage = mock(PhotoStorage.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ResourceService service = new ResourceService(repository, searchRepository, typeRepository,
            new AttributeValidator(), photoStorage, Fixtures.properties(), Fixtures.clock(), events);

    private final ResourceType roomType = Fixtures.roomType();

    @Test
    void createsResourceWithNormalizedAttributesAndPolicies() {
        when(typeRepository.findById(roomType.getId())).thenReturn(Optional.of(roomType));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Resource resource = service.create(command(Map.of("seats", 30, "projector", true),
                List.of(new AvailabilityWindow(1, LocalTime.of(8, 0), LocalTime.of(18, 0))), null));

        assertThat(resource.getName()).isEqualTo("Sala A-244");
        assertThat(resource.getAttributes()).containsEntry("seats", 30L).containsEntry("projector", true);
        assertThat(resource.isRequiresApproval()).isTrue();
        assertThat(resource.getMaxDurationMin()).isEqualTo(240);
        assertThat(resource.getAvailabilityWindows()).hasSize(1);
        assertThat(resource.getAllowedGroups()).containsExactly("/pracownicy");
    }

    @Test
    void invalidAttributesAreRejected() {
        when(typeRepository.findById(roomType.getId())).thenReturn(Optional.of(roomType));

        assertThatThrownBy(() -> service.create(command(Map.of("seats", "dużo"), List.of(), null)))
                .extracting("code").isEqualTo("INVALID_ATTRIBUTE_VALUE");
        verify(repository, never()).save(any());
    }

    @Test
    void overlappingWindowsAreRejected() {
        assertThatThrownBy(() -> ResourceService.validateWindows(List.of(
                new AvailabilityWindow(1, LocalTime.of(8, 0), LocalTime.of(12, 0)),
                new AvailabilityWindow(1, LocalTime.of(11, 0), LocalTime.of(15, 0)))))
                .extracting("code").isEqualTo("INVALID_AVAILABILITY_WINDOW");
        assertThatThrownBy(() -> ResourceService.validateWindows(List.of(
                new AvailabilityWindow(8, LocalTime.of(8, 0), LocalTime.of(12, 0)))))
                .extracting("code").isEqualTo("INVALID_AVAILABILITY_WINDOW");
    }

    @Test
    void updateWithStaleVersionIsConflict() {
        Resource existing = Fixtures.room("Sala");
        when(repository.findWithTypeById(existing.getId())).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.update(existing.getId(), command(Map.of("seats", 10), List.of(), 7)))
                .extracting("code").isEqualTo("CONCURRENT_MODIFICATION");
    }

    @Test
    void inactiveResourceIsHiddenFromPublicButVisibleForAdmin() {
        Resource inactive = Fixtures.room("Sala");
        inactive.setActive(false);
        when(repository.findWithTypeById(inactive.getId())).thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> service.get(inactive.getId(), false)).extracting("code").isEqualTo("RESOURCE_NOT_FOUND");
        assertThat(service.get(inactive.getId(), true)).isSameAs(inactive);
    }

    @Test
    void availableSearchAppliesWindowsGroupsAndPolicies() {
        Resource open = Fixtures.room("Otwarta");
        Resource staffOnly = Fixtures.room("Pracownicza");
        staffOnly.replaceAllowedGroups(Set.of("/pracownicy"));
        Resource shortOnly = Fixtures.room("Krótka");
        shortOnly.setMaxDurationMin(60);
        Resource weekendOnly = Fixtures.room("Weekendowa");
        weekendOnly.replaceAvailabilityWindows(List.of(new AvailabilityWindow(6, LocalTime.of(8, 0), LocalTime.of(20, 0))));
        Resource needsNotice = Fixtures.room("Z wyprzedzeniem");
        needsNotice.setMinAdvanceMin(60 * 24 * 30);
        List<Resource> all = List.of(open, staffOnly, shortOnly, weekendOnly, needsNotice);
        when(searchRepository.findAllIds(any())).thenReturn(all.stream().map(Resource::getId).toList());
        when(repository.findAllWithTypeByIdIn(any())).thenReturn(all);

        TimeRange monday = new TimeRange(warsaw("2026-12-07T12:00"), warsaw("2026-12-07T14:00"));
        PageResponse<Resource> result = service.findAvailable(
                new ResourceSearchCriteria(null, null, null, null, monday, false), Fixtures.user("/studenci"), 0, 20);

        assertThat(result.content()).containsExactly(open);
        assertThat(result.totalElements()).isEqualTo(1);
    }

    @Test
    void adminSeesGroupRestrictedResourcesAsAvailable() {
        Resource staffOnly = Fixtures.room("Pracownicza");
        staffOnly.replaceAllowedGroups(Set.of("/kadra"));
        TimeRange range = new TimeRange(warsaw("2026-12-07T12:00"), warsaw("2026-12-07T14:00"));

        assertThat(service.isBookable(staffOnly, range, Fixtures.admin(), Fixtures.NOW)).isTrue();
    }

    @Test
    void deactivationPublishesEventOnlyOnce() {
        Resource resource = Fixtures.room("Sala");
        when(repository.findWithTypeById(resource.getId())).thenReturn(Optional.of(resource));
        UUID adminId = UUID.randomUUID();

        service.deactivate(resource.getId(), adminId);
        service.deactivate(resource.getId(), adminId);

        assertThat(resource.isActive()).isFalse();
        verify(events, times(1)).publishEvent(new ResourceDeactivated(resource.getId(), "Sala", adminId));
    }

    @Test
    void checkInFlagIsStored() {
        when(typeRepository.findById(roomType.getId())).thenReturn(Optional.of(roomType));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        ResourceCommand base = command(Map.of("seats", 10), List.of(), null);

        Resource resource = service.create(new ResourceCommand(base.typeId(), base.name(), null, null,
                base.attributes(), false, true, null, null, List.of(), Set.of(), null));

        assertThat(resource.isCheckInRequired()).isTrue();
    }

    @Test
    void searchKeepsDatabaseOrder() {
        Resource a = Fixtures.room("A");
        Resource b = Fixtures.room("B");
        when(searchRepository.count(any())).thenReturn(2L);
        when(searchRepository.findIds(any(), eq(20), eq(0L))).thenReturn(List.of(b.getId(), a.getId()));
        when(repository.findAllWithTypeByIdIn(any())).thenReturn(List.of(a, b));

        assertThat(service.search(new ResourceSearchCriteria(null, null, null, null, null, false), 0, 20).getContent())
                .containsExactly(b, a);
    }

    @Test
    void photoOfUnsupportedTypeIsRejected() {
        assertThatThrownBy(() -> service.addPhoto(UUID.randomUUID(), "application/pdf", "a.pdf", 10,
                () -> new ByteArrayInputStream(new byte[0])))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    void photoIsStoredAndAttached() {
        Resource resource = Fixtures.room("Sala");
        when(repository.findWithTypeById(resource.getId())).thenReturn(Optional.of(resource));
        when(photoStorage.store(eq(resource.getId()), eq("png"), any())).thenReturn("r/1.png");

        ResourcePhoto photo = service.addPhoto(resource.getId(), "image/png", "plan.png", 100,
                () -> new ByteArrayInputStream(new byte[]{1}));

        assertThat(photo.getStoragePath()).isEqualTo("r/1.png");
        assertThat(resource.getPhotos()).containsExactly(photo);
    }

    @Test
    void deletingUnknownPhotoIsNotFound() {
        Resource resource = Fixtures.room("Sala");
        when(repository.findWithTypeById(resource.getId())).thenReturn(Optional.of(resource));

        assertThatThrownBy(() -> service.deletePhoto(resource.getId(), UUID.randomUUID()))
                .extracting("code").isEqualTo("PHOTO_NOT_FOUND");
        verify(photoStorage, never()).delete(anyString());
    }

    private ResourceCommand command(Map<String, Object> attributes, List<AvailabilityWindow> windows,
                                    Integer version) {
        return new ResourceCommand(roomType.getId(), "Sala A-244", "Sala wykładowa", "Budynek A", attributes,
                true, false, 240, 60, windows, Set.of("/pracownicy"), version);
    }
}
