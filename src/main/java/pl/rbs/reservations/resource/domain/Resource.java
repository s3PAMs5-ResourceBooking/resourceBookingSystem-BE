package pl.rbs.reservations.resource.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.resourcetype.domain.ResourceType;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Jednostka zasobu (sala, pojazd, sprzęt) wraz z politykami rezerwacji.
 */
@Entity
@Table(name = "resource")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Resource {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "type_id", nullable = false)
    private ResourceType type;

    @Column(nullable = false, length = 150)
    private String name;

    private String description;

    @Column(length = 200)
    private String location;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> attributes = new HashMap<>();

    @Column(name = "requires_approval", nullable = false)
    private boolean requiresApproval;

    /** Rezerwujący musi potwierdzić obecność, inaczej rezerwacja przechodzi w NO_SHOW. */
    @Column(name = "check_in_required", nullable = false)
    private boolean checkInRequired;

    @Column(name = "max_duration_min")
    private Integer maxDurationMin;

    @Column(name = "min_advance_min")
    private Integer minAdvanceMin;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Version
    @Column(nullable = false)
    private int version;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "availability_window", joinColumns = @JoinColumn(name = "resource_id"))
    private Set<AvailabilityWindow> availabilityWindows = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "resource_allowed_group", joinColumns = @JoinColumn(name = "resource_id"))
    @Column(name = "group_path", nullable = false)
    private Set<String> allowedGroups = new HashSet<>();

    @OneToMany(mappedBy = "resource", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private List<ResourcePhoto> photos = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Resource(ResourceType type, String name) {
        this.type = type;
        this.name = name;
    }

    public void replaceAttributes(Map<String, Object> normalized) {
        this.attributes = new HashMap<>(normalized);
    }

    public void replaceAvailabilityWindows(Collection<AvailabilityWindow> windows) {
        availabilityWindows.clear();
        availabilityWindows.addAll(windows);
    }

    public void replaceAllowedGroups(Collection<String> groups) {
        allowedGroups.clear();
        allowedGroups.addAll(groups);
    }

    /**
     * Czy przedział mieści się w jednym z okien dostępności. Brak okien = zasób dostępny całą dobę.
     * Rezerwacja musi zaczynać się i kończyć tego samego dnia (czas lokalny strefy {@code zone}).
     */
    public boolean isWithinAvailability(TimeRange range, ZoneId zone) {
        if (availabilityWindows.isEmpty()) {
            return true;
        }
        ZonedDateTime start = range.start().atZone(zone);
        ZonedDateTime end = range.end().atZone(zone);
        if (!start.toLocalDate().equals(end.toLocalDate())) {
            return false;
        }
        return availabilityWindows.stream()
                .anyMatch(window -> window.covers(start.getDayOfWeek(), start.toLocalTime(), end.toLocalTime()));
    }

    /**
     * Brak ograniczeń grupowych = zasób dla wszystkich. Członkostwo w podgrupie (np. {@code /kadra/it})
     * spełnia wymaganie grupy nadrzędnej ({@code /kadra}).
     */
    public boolean isAccessibleFor(Set<String> userGroups) {
        if (allowedGroups.isEmpty()) {
            return true;
        }
        return userGroups.stream().anyMatch(userGroup -> allowedGroups.stream()
                .anyMatch(allowed -> userGroup.equals(allowed) || userGroup.startsWith(allowed + "/")));
    }

    public Duration maxDuration() {
        return maxDurationMin == null ? null : Duration.ofMinutes(maxDurationMin);
    }

    public Duration minAdvance() {
        return minAdvanceMin == null ? null : Duration.ofMinutes(minAdvanceMin);
    }

    public ResourcePhoto addPhoto(String storagePath, String contentType, String originalFilename, long size) {
        int nextOrder = photos.stream().mapToInt(ResourcePhoto::getSortOrder).max().orElse(-1) + 1;
        ResourcePhoto photo = new ResourcePhoto(this, storagePath, contentType, originalFilename, size, nextOrder);
        photos.add(photo);
        return photo;
    }
}
