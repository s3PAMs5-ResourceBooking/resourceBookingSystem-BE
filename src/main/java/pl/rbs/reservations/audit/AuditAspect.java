package pl.rbs.reservations.audit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Zapisuje do {@code audit_log} każdą udaną operację oznaczoną {@link Audited}.
 * Aspekt ma pierwszeństwo przed {@code @Transactional} ({@code @Order(0)}), więc owija transakcję
 * biznesową: wpis powstaje dopiero po jej zatwierdzeniu, we własnej transakcji — operacje wycofane
 * nie trafiają do dziennika.
 */
@Slf4j
@Aspect
@Component
@Order(0)
@RequiredArgsConstructor
public class AuditAspect {

    private final AuditService auditService;
    private final AppUserRepository userRepository;

    @AfterReturning(pointcut = "@annotation(audited)", returning = "result")
    public void audit(JoinPoint joinPoint, Audited audited, Object result) {
        try {
            MethodSignature signature = (MethodSignature) joinPoint.getSignature();
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("operation", signature.getDeclaringType().getSimpleName() + "." + signature.getName());
            auditService.record(currentActorId(), audited.action(), audited.entityType(),
                    resolveEntityId(result, joinPoint.getArgs()), details);
        } catch (RuntimeException ex) {
            // audyt nie może przerwać operacji biznesowej
            log.error("Nie udało się zapisać wpisu audytu {}", audited.action(), ex);
        }
    }

    UUID currentActorId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwt)) {
            return null; // akcja systemowa (scheduler, listener)
        }
        return userRepository.findByKeycloakId(jwt.getToken().getSubject()).map(AppUser::getId).orElse(null);
    }

    static UUID resolveEntityId(Object result, Object[] args) {
        UUID fromResult = idOf(result);
        if (fromResult != null) {
            return fromResult;
        }
        for (Object arg : args) {
            if (arg instanceof UUID id) {
                return id;
            }
        }
        return null;
    }

    private static UUID idOf(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof UUID id) {
            return id;
        }
        for (String accessor : new String[]{"getId", "id"}) {
            try {
                Method method = value.getClass().getMethod(accessor);
                if (method.invoke(value) instanceof UUID id) {
                    return id;
                }
            } catch (ReflectiveOperationException ignored) {
                // brak akcesora — próbujemy kolejnego
            }
        }
        return null;
    }
}
