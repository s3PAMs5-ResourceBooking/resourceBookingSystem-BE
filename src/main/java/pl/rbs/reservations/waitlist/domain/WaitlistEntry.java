package pl.rbs.reservations.waitlist.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import org.hibernate.annotations.UpdateTimestamp;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.user.domain.AppUser;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Wpis listy oczekujących na zajęty termin zasobu.
 */
@Entity
@Table(name = "waitlist_entry")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WaitlistEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "resource_id", nullable = false)
    private Resource resource;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private WaitlistStatus status = WaitlistStatus.WAITING;

    @Column(name = "notified_at")
    private Instant notifiedAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "fulfilled_reservation_id")
    private UUID fulfilledReservationId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public WaitlistEntry(Resource resource, AppUser user, TimeRange range) {
        this.resource = resource;
        this.user = user;
        this.startAt = range.start();
        this.endAt = range.end();
    }

    public TimeRange range() {
        return new TimeRange(startAt, endAt);
    }

    /** Zwolniony termin: oczekujący dostaje okno wyłączności na rezerwację. */
    public void offer(Instant now, Duration exclusivity) {
        requireStatus(WaitlistStatus.WAITING);
        this.status = WaitlistStatus.NOTIFIED;
        this.notifiedAt = now;
        Instant holdEnd = now.plus(exclusivity);
        // okno wyłączności nie trwa dłużej niż do początku terminu
        this.expiresAt = holdEnd.isBefore(startAt) ? holdEnd : startAt;
    }

    public void expire() {
        if (WaitlistStatus.ACTIVE.contains(status)) {
            this.status = WaitlistStatus.EXPIRED;
        }
    }

    public void fulfil(UUID reservationId) {
        if (!WaitlistStatus.ACTIVE.contains(status)) {
            return;
        }
        this.status = WaitlistStatus.FULFILLED;
        this.fulfilledReservationId = reservationId;
    }

    public void cancel() {
        if (!WaitlistStatus.ACTIVE.contains(status)) {
            throw ApiException.conflict(ErrorCodes.INVALID_STATUS_TRANSITION,
                    "Wpis w stanie " + status + " nie jest już aktywny.");
        }
        this.status = WaitlistStatus.CANCELLED;
    }

    public boolean isHolding(Instant now) {
        return status == WaitlistStatus.NOTIFIED && expiresAt != null && expiresAt.isAfter(now);
    }

    public boolean isOwnedBy(UUID userId) {
        return user.getId().equals(userId);
    }

    private void requireStatus(WaitlistStatus expected) {
        if (status != expected) {
            throw ApiException.conflict(ErrorCodes.INVALID_STATUS_TRANSITION,
                    "Wpis w stanie " + status + ", oczekiwano " + expected + ".");
        }
    }
}
