package pl.rbs.reservations.calendar;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.rbs.reservations.audit.Audited;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.config.AppProperties;
import pl.rbs.reservations.reservation.domain.ReservationStatus;
import pl.rbs.reservations.reservation.infrastructure.ReservationRepository;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * Eksport rezerwacji do iCalendar: plik {@code .ics} oraz prywatny link subskrypcyjny z tokenem.
 */
@Service
@RequiredArgsConstructor
public class CalendarService {

    static final Duration PAST = Duration.ofDays(31);
    static final Duration FUTURE = Duration.ofDays(366);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ReservationRepository reservationRepository;
    private final AppUserRepository userRepository;
    private final IcsCalendarWriter writer;
    private final AppProperties properties;
    private final Clock clock;

    @Transactional(readOnly = true)
    public String exportForUser(UUID userId) {
        AppUser user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound(
                ErrorCodes.USER_NOT_FOUND, "Nie znaleziono użytkownika."));
        return render(user);
    }

    /**
     * Feed dla klientów kalendarza (Google, Apple, Outlook) — bez tokenu Bearer, uwierzytelnienie
     * przez nieodgadywalny token w adresie. Token zablokowanego konta przestaje działać.
     */
    @Transactional(readOnly = true)
    public String feed(String token) {
        AppUser user = Optional.ofNullable(token)
                .filter(t -> !t.isBlank())
                .flatMap(userRepository::findByIcalToken)
                .filter(u -> !u.isBlocked())
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.ICAL_TOKEN_NOT_FOUND,
                        "Nieznany lub unieważniony link kalendarza."));
        return render(user);
    }

    @Transactional(readOnly = true)
    public Optional<String> subscriptionUrl(UUID userId) {
        return userRepository.findById(userId).map(AppUser::getIcalToken).map(this::url);
    }

    /** Nowy token unieważnia poprzedni link (np. gdy wyciekł). */
    @Audited(action = "ICAL_TOKEN_REGENERATED", entityType = "USER")
    @Transactional
    public String regenerateToken(UUID userId) {
        AppUser user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound(
                ErrorCodes.USER_NOT_FOUND, "Nie znaleziono użytkownika."));
        user.setIcalToken(newToken());
        return url(user.getIcalToken());
    }

    String url(String token) {
        return properties.publicApiUrl() + "/api/calendar/" + token + ".ics";
    }

    static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String render(AppUser user) {
        Instant now = clock.instant();
        TimeRange range = new TimeRange(now.minus(PAST), now.plus(FUTURE));
        return writer.write("Rezerwacje — " + user.getEmail(),
                reservationRepository.findForUser(user.getId(), range.start(), range.end(), ReservationStatus.ACTIVE),
                now);
    }
}
