package pl.rbs.reservations.reservation.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import pl.rbs.reservations.reservation.domain.ReservationSeries;

import java.util.UUID;

public interface ReservationSeriesRepository extends JpaRepository<ReservationSeries, UUID> {
}
