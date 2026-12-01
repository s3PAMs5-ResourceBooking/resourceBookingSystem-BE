package pl.rbs.reservations.user.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppUserTest {

    @Test
    void seededAccountCanBeLinkedOnce() {
        AppUser user = new AppUser("seed:jan@test.local", "jan@test.local");
        assertThat(user.isSeeded()).isTrue();

        user.linkKeycloakAccount("kc-123");

        assertThat(user.getKeycloakId()).isEqualTo("kc-123");
        assertThat(user.isSeeded()).isFalse();
        assertThatThrownBy(() -> user.linkKeycloakAccount("kc-evil")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void regularAccountCannotBeRelinked() {
        AppUser user = new AppUser("kc-123", "jan@test.local");

        assertThatThrownBy(() -> user.linkKeycloakAccount("kc-other")).isInstanceOf(IllegalStateException.class);
        assertThat(user.getKeycloakId()).isEqualTo("kc-123");
    }
}
