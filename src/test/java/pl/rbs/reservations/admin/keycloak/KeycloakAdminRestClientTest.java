package pl.rbs.reservations.admin.keycloak;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import pl.rbs.reservations.admin.keycloak.KeycloakAdminClient.KeycloakGroup;
import pl.rbs.reservations.admin.keycloak.KeycloakAdminClient.LoginEvent;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.config.AppProperties;
import pl.rbs.reservations.testsupport.Fixtures;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class KeycloakAdminRestClientTest {

    private static final String KC = "http://kc";
    private static final String TOKEN_URL = KC + "/realms/reservations/protocol/openid-connect/token";
    private static final String TOKEN_JSON = "{\"access_token\":\"abc\",\"expires_in\":300}";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final KeycloakAdminRestClient client = new KeycloakAdminRestClient(enabled(true), builder, Fixtures.clock());

    @Test
    void disablesUserWithServiceAccountTokenAndCachesToken() {
        server.expect(once(), requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=client_credentials")))
                .andRespond(withSuccess(TOKEN_JSON, MediaType.APPLICATION_JSON));
        server.expect(requestTo(KC + "/admin/realms/reservations/users/kc-1"))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(header("Authorization", "Bearer abc"))
                .andExpect(content().json("{\"enabled\":false}"))
                .andRespond(withSuccess());
        server.expect(requestTo(KC + "/admin/realms/reservations/users/kc-1/logout"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer abc"))
                .andRespond(withSuccess());

        client.setEnabled("kc-1", false);
        client.logout("kc-1");

        server.verify();
    }

    @Test
    void groupsAreFlattenedWithSubgroups() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withSuccess(TOKEN_JSON, MediaType.APPLICATION_JSON));
        server.expect(requestTo(KC + "/admin/realms/reservations/groups?briefRepresentation=false"))
                .andRespond(withSuccess("""
                        [{"id":"1","name":"pracownicy","path":"/pracownicy",
                          "subGroups":[{"id":"2","name":"it","path":"/pracownicy/it","subGroups":[]}]},
                         {"id":"3","name":"studenci","path":"/studenci"}]""", MediaType.APPLICATION_JSON));

        List<KeycloakGroup> groups = client.groups();

        assertThat(groups).extracting(KeycloakGroup::path)
                .containsExactly("/pracownicy", "/pracownicy/it", "/studenci");
    }

    @Test
    void loginEventsAreMapped() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withSuccess(TOKEN_JSON, MediaType.APPLICATION_JSON));
        server.expect(requestTo(KC + "/admin/realms/reservations/events?type=LOGIN&type=LOGIN_ERROR&type=LOGOUT"
                        + "&first=0&max=20&user=kc-1"))
                .andRespond(withSuccess("""
                        [{"time":1764493200000,"type":"LOGIN_ERROR","userId":"kc-1","ipAddress":"10.0.0.1",
                          "clientId":"reservation-frontend","error":"invalid_user_credentials",
                          "details":{"username":"jan"}}]""", MediaType.APPLICATION_JSON));

        List<LoginEvent> events = client.loginEvents(0, 20, "kc-1");

        assertThat(events).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo("LOGIN_ERROR");
            assertThat(e.error()).isEqualTo("invalid_user_credentials");
            assertThat(e.time()).isNotNull();
            assertThat(e.details()).containsEntry("username", "jan");
        });
    }

    @Test
    void serverErrorBecomesServiceUnavailable() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> client.setEnabled("kc-1", true))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus().value()).isEqualTo(503))
                .extracting("code").isEqualTo("KEYCLOAK_UNAVAILABLE");
    }

    @Test
    void disabledIntegrationDoesNotCallKeycloak() {
        RestClient.Builder otherBuilder = RestClient.builder();
        MockRestServiceServer otherServer = MockRestServiceServer.bindTo(otherBuilder).build();
        KeycloakAdminRestClient disabled = new KeycloakAdminRestClient(enabled(false), otherBuilder, Fixtures.clock());

        assertThatThrownBy(() -> disabled.groups()).extracting("code").isEqualTo("KEYCLOAK_UNAVAILABLE");
        otherServer.verify();
    }

    private static AppProperties enabled(boolean enabled) {
        AppProperties base = Fixtures.properties();
        return new AppProperties(base.timeZone(), base.frontendUrl(), base.publicApiUrl(),
                new AppProperties.Keycloak(base.keycloak().issuerUri(), null, "reservation-backend",
                        new AppProperties.Admin(enabled, KC, "reservations", "reservation-backend", "secret")),
                base.reservation(), base.waitlist(), base.mail(), base.storage());
    }
}
