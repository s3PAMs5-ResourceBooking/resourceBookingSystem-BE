package pl.rbs.reservations.waitlist.domain;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.testsupport.Fixtures;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.rbs.reservations.testsupport.Fixtures.NOW;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class WaitlistEntryTest {

    private final Duration window = Duration.ofMinutes(30);

    @Test
    void offerOpensExclusivityWindow() {
        WaitlistEntry entry = entry("2026-12-07T10:00");

        entry.offer(NOW, window);

        assertThat(entry.getStatus()).isEqualTo(WaitlistStatus.NOTIFIED);
        assertThat(entry.getNotifiedAt()).isEqualTo(NOW);
        assertThat(entry.getExpiresAt()).isEqualTo(NOW.plus(window));
        assertThat(entry.isHolding(NOW.plusSeconds(60))).isTrue();
        assertThat(entry.isHolding(NOW.plus(window))).isFalse();
    }

    @Test
    void exclusivityNeverOutlastsTheSlotStart() {
        // termin zaczyna się za 10 minut — okno wyłączności kończy się wraz z jego początkiem
        WaitlistEntry entry = entry("2026-11-30T10:10");

        entry.offer(NOW, window);

        assertThat(entry.getExpiresAt()).isEqualTo(warsaw("2026-11-30T10:10"));
    }

    @Test
    void onlyWaitingEntryCanBeOffered() {
        WaitlistEntry entry = entry("2026-12-07T10:00");
        entry.offer(NOW, window);

        assertThatThrownBy(() -> entry.offer(NOW, window)).extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
    }

    @Test
    void fulfilLinksReservation() {
        WaitlistEntry entry = entry("2026-12-07T10:00");
        entry.offer(NOW, window);
        UUID reservationId = UUID.randomUUID();

        entry.fulfil(reservationId);

        assertThat(entry.getStatus()).isEqualTo(WaitlistStatus.FULFILLED);
        assertThat(entry.getFulfilledReservationId()).isEqualTo(reservationId);
    }

    @Test
    void finishedEntryIgnoresExpireAndFulfil() {
        WaitlistEntry entry = entry("2026-12-07T10:00");
        entry.cancel();

        entry.expire();
        entry.fulfil(UUID.randomUUID());

        assertThat(entry.getStatus()).isEqualTo(WaitlistStatus.CANCELLED);
        assertThatThrownBy(entry::cancel).extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
    }

    @Test
    void expireEndsHold() {
        WaitlistEntry entry = entry("2026-12-07T10:00");
        entry.offer(NOW, window);

        entry.expire();

        assertThat(entry.getStatus()).isEqualTo(WaitlistStatus.EXPIRED);
        assertThat(entry.isHolding(NOW)).isFalse();
    }

    private static WaitlistEntry entry(String localStart) {
        Instant start = warsaw(localStart);
        return Fixtures.withId(new WaitlistEntry(Fixtures.room("Sala"), Fixtures.appUser(Fixtures.user()),
                new TimeRange(start, start.plus(Duration.ofHours(1)))));
    }
}
