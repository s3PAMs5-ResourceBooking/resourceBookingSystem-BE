package pl.rbs.reservations.calendar;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.reservation.infrastructure.ReservationRepository;
import pl.rbs.reservations.testsupport.Fixtures;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CalendarServiceTest {

    private final ReservationRepository reservations = mock(ReservationRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final CalendarService service = new CalendarService(reservations, users, new IcsCalendarWriter(),
            Fixtures.properties(), Fixtures.clock());

    private final AppUser user = Fixtures.appUser(Fixtures.user());

    @Test
    void feedForValidTokenRendersCalendar() {
        user.setIcalToken("secret-token");
        when(users.findByIcalToken("secret-token")).thenReturn(Optional.of(user));
        when(reservations.findForUser(eq(user.getId()), any(), any(), any())).thenReturn(List.of());

        assertThat(service.feed("secret-token")).contains("BEGIN:VCALENDAR");
    }

    @Test
    void unknownOrBlankTokenIsNotFound() {
        assertThatThrownBy(() -> service.feed("nope")).extracting("code").isEqualTo("ICAL_TOKEN_NOT_FOUND");
        assertThatThrownBy(() -> service.feed(" ")).extracting("code").isEqualTo("ICAL_TOKEN_NOT_FOUND");
    }

    @Test
    void blockedUserFeedStopsWorking() {
        user.setBlocked(true);
        when(users.findByIcalToken("t")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.feed("t")).extracting("code").isEqualTo("ICAL_TOKEN_NOT_FOUND");
    }

    @Test
    void regeneratingTokenInvalidatesPreviousLink() {
        user.setIcalToken("old");
        when(users.findById(user.getId())).thenReturn(Optional.of(user));

        String url = service.regenerateToken(user.getId());

        assertThat(user.getIcalToken()).isNotEqualTo("old").hasSize(43);
        assertThat(url).isEqualTo("http://localhost:8080/api/calendar/" + user.getIcalToken() + ".ics");
    }

    @Test
    void tokensAreUnique() {
        assertThat(CalendarService.newToken()).isNotEqualTo(CalendarService.newToken());
    }
}
