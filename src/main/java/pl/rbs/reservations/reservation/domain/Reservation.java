package pl.rbs.reservations.reservation.domain;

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
import jakarta.persistence.Version;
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
 * Rezerwacja zasobu na przedział [startAt, endAt). Przejścia stanów pilnuje sama encja.
 */
@Entity
@Table(name = "reservation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "resource_id", nullable = false)
    private Resource resource;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @ManyToOne
    @JoinColumn(name = "series_id")
    private ReservationSeries series;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Column(nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ReservationStatus status;

    @Version
    @Column(nullable = false)
    private int version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "reject_reason")
    private String rejectReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    /** Kopia {@code resource.checkInRequired} z chwili rezerwacji. */
    @Column(name = "check_in_required", nullable = false)
    private boolean checkInRequired;

    @Column(name = "checked_in_at")
    private Instant checkedInAt;

    public Reservation(Resource resource, AppUser user, TimeRange range, String title, ReservationStatus status) {
        this.resource = resource;
        this.user = user;
        this.startAt = range.start();
        this.endAt = range.end();
        this.title = title;
        this.status = status;
        this.checkInRequired = resource.isCheckInRequired();
    }

    public TimeRange range() {
        return new TimeRange(startAt, endAt);
    }

    public boolean isOwnedBy(UUID userId) {
        return user.getId().equals(userId);
    }

    public void attachToSeries(ReservationSeries series) {
        this.series = series;
    }

    public void approve(UUID adminId, Instant now) {
        requireStatus(ReservationStatus.PENDING);
        this.status = ReservationStatus.APPROVED;
        this.decidedAt = now;
        this.decidedBy = adminId;
    }

    /**
     * @param adminId {@code null} dla automatycznego odrzucenia przez system
     */
    public void reject(UUID adminId, String reason, Instant now) {
        requireStatus(ReservationStatus.PENDING);
        this.status = ReservationStatus.REJECTED;
        this.decidedAt = now;
        this.decidedBy = adminId;
        this.rejectReason = reason;
    }

    public void cancel(UUID byUserId, Instant now) {
        if (!status.isActive()) {
            throw invalidTransition(ReservationStatus.CANCELLED);
        }
        if (!endAt.isAfter(now)) {
            throw ApiException.unprocessable(ErrorCodes.RESERVATION_ALREADY_FINISHED,
                    "Nie można anulować rezerwacji, która już się zakończyła.");
        }
        this.status = ReservationStatus.CANCELLED;
        this.cancelledAt = now;
        this.cancelledBy = byUserId;
    }

    /**
     * Potwierdzenie obecności: możliwe od {@code opensBefore} przed rozpoczęciem do {@code grace}
     * po rozpoczęciu (i nie później niż do końca rezerwacji). Ponowne potwierdzenie nic nie zmienia.
     */
    public void checkIn(Instant now, Duration opensBefore, Duration grace) {
        if (status != ReservationStatus.APPROVED) {
            throw ApiException.conflict(ErrorCodes.INVALID_STATUS_TRANSITION,
                    "Obecność można potwierdzić tylko dla zatwierdzonej rezerwacji (stan: " + status + ").");
        }
        if (checkedInAt != null) {
            return;
        }
        if (now.isBefore(startAt.minus(opensBefore))) {
            throw ApiException.unprocessable(ErrorCodes.CHECK_IN_NOT_OPEN,
                    "Obecność można potwierdzić najwcześniej " + opensBefore.toMinutes() + " min przed rozpoczęciem.");
        }
        Instant deadline = checkInDeadline(grace);
        if (!now.isBefore(deadline)) {
            throw ApiException.unprocessable(ErrorCodes.CHECK_IN_CLOSED,
                    "Minął czas na potwierdzenie obecności.");
        }
        this.checkedInAt = now;
    }

    /** Ostatnia chwila na potwierdzenie obecności. */
    public Instant checkInDeadline(Duration grace) {
        Instant afterStart = startAt.plus(grace);
        return afterStart.isBefore(endAt) ? afterStart : endAt;
    }

    /** Brak potwierdzenia obecności — termin wraca do puli. */
    public void markNoShow() {
        if (status != ReservationStatus.APPROVED || !checkInRequired || checkedInAt != null) {
            throw invalidTransition(ReservationStatus.NO_SHOW);
        }
        this.status = ReservationStatus.NO_SHOW;
    }

    /**
     * Zmiana terminu lub tytułu. Jeśli zasób wymaga akceptacji, nowy termin wraca do stanu PENDING.
     */
    public void reschedule(TimeRange newRange, String newTitle, boolean requiresApproval, Instant now) {
        if (!status.isActive()) {
            throw invalidTransition(status);
        }
        if (!endAt.isAfter(now)) {
            throw ApiException.unprocessable(ErrorCodes.RESERVATION_ALREADY_FINISHED,
                    "Nie można zmienić rezerwacji, która już się zakończyła.");
        }
        boolean timeChanged = !newRange.start().equals(startAt) || !newRange.end().equals(endAt);
        this.startAt = newRange.start();
        this.endAt = newRange.end();
        this.title = newTitle;
        if (timeChanged && requiresApproval) {
            this.status = ReservationStatus.PENDING;
            this.decidedAt = null;
            this.decidedBy = null;
        }
    }

    private void requireStatus(ReservationStatus expected) {
        if (status != expected) {
            throw invalidTransition(expected);
        }
    }

    private ApiException invalidTransition(ReservationStatus target) {
        return ApiException.conflict(ErrorCodes.INVALID_STATUS_TRANSITION,
                "Rezerwacji w stanie " + status + " nie można przeprowadzić do stanu " + target + ".");
    }
}
