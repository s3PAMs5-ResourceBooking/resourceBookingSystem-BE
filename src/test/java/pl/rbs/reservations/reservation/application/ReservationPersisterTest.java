package pl.rbs.reservations.reservation.application;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.reservation.domain.Reservation;
import pl.rbs.reservations.reservation.infrastructure.ReservationRepository;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReservationPersisterTest {

    private final ReservationRepository repository = mock(ReservationRepository.class);
    private final ReservationPersister persister = new ReservationPersister(repository);
    private final Reservation reservation = mock(Reservation.class);

    @Test
    void exclusionViolationFromConcurrentInsertBecomesConflict() {
        when(repository.saveAndFlush(reservation)).thenThrow(new DataIntegrityViolationException("x",
                new SQLException("conflicting key value violates exclusion constraint", "23P01")));

        assertThatThrownBy(() -> persister.saveAndCheck(reservation))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getCode()).isEqualTo("RESERVATION_CONFLICT");
                    assertThat(api.getStatus().value()).isEqualTo(409);
                    assertThat(api.getProperties()).containsEntry("waitlistAvailable", true);
                });
    }

    @Test
    void otherIntegrityErrorsArePropagated() {
        DataIntegrityViolationException fkError = new DataIntegrityViolationException("fk",
                new SQLException("violates foreign key", "23503"));
        when(repository.saveAndFlush(reservation)).thenThrow(fkError);

        assertThatThrownBy(() -> persister.saveAndCheck(reservation)).isSameAs(fkError);
    }

    @Test
    void successfulSaveReturnsEntity() {
        when(repository.saveAndFlush(reservation)).thenReturn(reservation);

        assertThat(persister.saveAndCheck(reservation)).isSameAs(reservation);
    }
}
