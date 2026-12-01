package pl.rbs.reservations.calendar;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.security.CurrentUserProvider;

import java.nio.charset.StandardCharsets;
import java.util.Map;

@Tag(name = "Kalendarz iCalendar")
@RestController
@RequiredArgsConstructor
public class CalendarController {

    static final MediaType TEXT_CALENDAR = new MediaType("text", "calendar", StandardCharsets.UTF_8);

    private final CalendarService service;
    private final CurrentUserProvider currentUserProvider;

    @Operation(summary = "Pobranie pliku .ics z moimi rezerwacjami")
    @GetMapping("/api/reservations/me/export.ics")
    public ResponseEntity<String> export() {
        return ResponseEntity.ok()
                .contentType(TEXT_CALENDAR)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("rezerwacje.ics").build().toString())
                .body(service.exportForUser(currentUserProvider.require().id()));
    }

    @Operation(summary = "Prywatny feed iCalendar do subskrypcji w Google/Apple/Outlook (token w adresie)")
    @GetMapping("/api/calendar/{token}.ics")
    public ResponseEntity<String> feed(@PathVariable String token) {
        return ResponseEntity.ok().contentType(TEXT_CALENDAR).body(service.feed(token));
    }

    @Operation(summary = "Mój link subskrypcyjny kalendarza (null, jeśli jeszcze nie wygenerowany)")
    @GetMapping("/api/me/calendar-subscription")
    public Map<String, String> subscription() {
        String url = service.subscriptionUrl(currentUserProvider.require().id()).orElse(null);
        return url == null ? Map.of() : Map.of("url", url);
    }

    @Operation(summary = "Wygenerowanie nowego linku subskrypcyjnego (unieważnia poprzedni)")
    @PostMapping("/api/me/calendar-subscription")
    public Map<String, String> regenerate() {
        return Map.of("url", service.regenerateToken(currentUserProvider.require().id()));
    }
}
