package pl.rbs.reservations.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Odpowiedzi 401/403 z warstwy filtrów w tym samym formacie Problem Details co reszta API.
 */
final class ProblemJsonSecurityHandlers {

    private ProblemJsonSecurityHandlers() {
    }

    static AuthenticationEntryPoint authenticationEntryPoint() {
        BearerTokenAuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
        return (HttpServletRequest request, HttpServletResponse response, AuthenticationException ex) -> {
            bearer.commence(request, response, ex); // ustawia nagłówek WWW-Authenticate
            write(response, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Brak uwierzytelnienia",
                    "Żądanie wymaga ważnego tokenu Bearer.");
        };
    }

    static AccessDeniedHandler accessDeniedHandler() {
        return (HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex) ->
                write(response, HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Brak uprawnień",
                        "Nie masz uprawnień do wykonania tej operacji.");
    }

    static String body(HttpStatus status, String code, String title, String detail) {
        return "{\"type\":\"https://reservations.local/errors/" + code.toLowerCase().replace('_', '-') + "\","
                + "\"title\":\"" + title + "\",\"status\":" + status.value() + ","
                + "\"detail\":\"" + detail + "\",\"code\":\"" + code + "\"}";
    }

    private static void write(HttpServletResponse response, HttpStatus status, String code, String title,
                              String detail) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(body(status, code, title, detail));
    }
}
