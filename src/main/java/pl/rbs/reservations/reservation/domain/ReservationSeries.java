package pl.rbs.reservations.reservation.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.user.domain.AppUser;

import java.time.Instant;
import java.util.UUID;

/**
 * Seria rezerwacji cyklicznych (RRULE RFC 5545). Wystąpienia to zwykłe wiersze {@code reservation}.
 */
@Entity
@Table(name = "reservation_series")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReservationSeries {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @ManyToOne(optional = false)
    @JoinColumn(name = "resource_id", nullable = false)
    private Resource resource;

    @Column(nullable = false)
    private String rrule;

    @Column(name = "first_start_at", nullable = false)
    private Instant firstStartAt;

    @Column(name = "duration_min", nullable = false)
    private int durationMin;

    @Column(name = "time_zone", nullable = false, length = 64)
    private String timeZone;

    @Column(nullable = false, length = 200)
    private String title;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    public ReservationSeries(AppUser user, Resource resource, String rrule, Instant firstStartAt, int durationMin,
                             String timeZone, String title) {
        this.user = user;
        this.resource = resource;
        this.rrule = rrule;
        this.firstStartAt = firstStartAt;
        this.durationMin = durationMin;
        this.timeZone = timeZone;
        this.title = title;
    }

    public void markCancelled(Instant now) {
        this.cancelledAt = now;
    }
}
