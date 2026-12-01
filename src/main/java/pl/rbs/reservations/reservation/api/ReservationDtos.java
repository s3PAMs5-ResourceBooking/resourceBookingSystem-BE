package pl.rbs.reservations.reservation.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.domain.ReservationStatus;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

public final class ReservationDtos {

    private ReservationDtos() {
    }

    public record CreateReservationRequest(@NotNull UUID resourceId, @NotNull OffsetDateTime startAt,
                                           @NotNull OffsetDateTime endAt, @NotBlank @Size(max = 200) String title) {
    }

    public record UpdateReservationRequest(@NotNull OffsetDateTime startAt, @NotNull OffsetDateTime endAt,
                                           @NotBlank @Size(max = 200) String title, Integer version) {
    }

    public record RejectRequest(@NotBlank @Size(max = 1000) String reason) {
    }

    public record ResourceRef(UUID id, String name, String location) {
    }

    public record UserRef(UUID id, String email, String firstName, String lastName) {
    }

    public record ReservationResponse(UUID id, ResourceRef resource, UserRef user, String title, Instant startAt,
                                      Instant endAt, ReservationStatus status, UUID seriesId, Instant createdAt,
                                      Instant decidedAt, String rejectReason, Instant cancelledAt,
                                      boolean checkInRequired, Instant checkedInAt, int version) {

        public static ReservationResponse from(Reservation r) {
            return new ReservationResponse(r.getId(),
                    new ResourceRef(r.getResource().getId(), r.getResource().getName(), r.getResource().getLocation()),
                    new UserRef(r.getUser().getId(), r.getUser().getEmail(), r.getUser().getFirstName(),
                            r.getUser().getLastName()),
                    r.getTitle(), r.getStartAt(), r.getEndAt(), r.getStatus(),
                    r.getSeries() == null ? null : r.getSeries().getId(),
                    r.getCreatedAt(), r.getDecidedAt(), r.getRejectReason(), r.getCancelledAt(),
                    r.isCheckInRequired(), r.getCheckedInAt(), r.getVersion());
        }
    }

    /**
     * Zajęty blok w kalendarzu zasobu — bez danych osoby rezerwującej (poza flagą {@code mine}).
     */
    public record OccupancySlot(Instant startAt, Instant endAt, ReservationStatus status, boolean mine) {

        public static OccupancySlot from(Reservation r, UUID currentUserId) {
            return new OccupancySlot(r.getStartAt(), r.getEndAt(), r.getStatus(), r.isOwnedBy(currentUserId));
        }
    }
}
