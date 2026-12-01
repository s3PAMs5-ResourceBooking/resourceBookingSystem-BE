package pl.rbs.reservations.audit;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.rbs.reservations.admin.keycloak.KeycloakAdminClient;
import pl.rbs.reservations.admin.keycloak.KeycloakAdminClient.LoginEvent;
import pl.rbs.reservations.audit.AuditService.AuditQuery;
import pl.rbs.reservations.common.PageResponse;
import pl.rbs.reservations.common.Paging;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Tag(name = "Administracja — audyt")
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminAuditController {

    private final AuditService auditService;
    private final KeycloakAdminClient keycloak;

    @Operation(summary = "Dziennik operacji biznesowych (@Audited), od najnowszych")
    @GetMapping("/audit-logs")
    public PageResponse<AuditLogResponse> auditLogs(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        AuditQuery query = new AuditQuery(action, entityType, entityId, actorId,
                from == null ? null : from.toInstant(), to == null ? null : to.toInstant());
        return PageResponse.of(auditService.search(query, PageRequest.of(Paging.page(page), Paging.size(size),
                Sort.by(Sort.Direction.DESC, "occurredAt"))), AuditLogResponse::from);
    }

    @Operation(summary = "Zdarzenia logowania z Keycloak (LOGIN, LOGIN_ERROR, LOGOUT)")
    @GetMapping("/login-events")
    public List<LoginEvent> loginEvents(@RequestParam(required = false) String keycloakUserId,
                                        @RequestParam(required = false) Integer page,
                                        @RequestParam(required = false) Integer size) {
        int pageSize = Paging.size(size);
        return keycloak.loginEvents(Paging.page(page) * pageSize, pageSize, keycloakUserId);
    }

    public record AuditLogResponse(UUID id, Instant occurredAt, UUID actorId, String action, String entityType,
                                   UUID entityId, Map<String, Object> details) {
        static AuditLogResponse from(AuditLog log) {
            return new AuditLogResponse(log.getId(), log.getOccurredAt(), log.getActorId(), log.getAction(),
                    log.getEntityType(), log.getEntityId(), log.getDetails());
        }
    }
}
