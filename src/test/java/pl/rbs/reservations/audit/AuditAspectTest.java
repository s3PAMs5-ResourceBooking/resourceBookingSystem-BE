package pl.rbs.reservations.audit;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;
import pl.rbs.reservations.security.TestJwts;
import pl.rbs.reservations.user.domain.AppUser;
import pl.rbs.reservations.user.infrastructure.AppUserRepository;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuditAspectTest {

    private final AuditService auditService = mock(AuditService.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final AuditAspect aspect = new AuditAspect(auditService, users);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void entityIdIsTakenFromResultGetter() {
        UUID id = UUID.randomUUID();
        assertThat(AuditAspect.resolveEntityId(new WithGetter(id), new Object[]{})).isEqualTo(id);
    }

    @Test
    void entityIdIsTakenFromRecordAccessor() {
        UUID id = UUID.randomUUID();
        assertThat(AuditAspect.resolveEntityId(new WithRecordId(id), new Object[]{})).isEqualTo(id);
    }

    @Test
    void entityIdFallsBackToFirstUuidArgument() {
        UUID id = UUID.randomUUID();
        assertThat(AuditAspect.resolveEntityId(null, new Object[]{"x", id})).isEqualTo(id);
        assertThat(AuditAspect.resolveEntityId("no id", new Object[]{})).isNull();
    }

    @Test
    void recordsActionWithCurrentActor() {
        AppUser actor = new AppUser("kc-1", "a@test.local");
        UUID actorId = UUID.randomUUID();
        ReflectionTestUtils.setField(actor, "id", actorId);
        when(users.findByKeycloakId("kc-1")).thenReturn(Optional.of(actor));
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(TestJwts.builder("kc-1").build()));
        UUID entityId = UUID.randomUUID();

        aspect.audit(joinPoint(), audited(), new WithRecordId(entityId));

        verify(auditService).record(eq(actorId), eq("THING_CREATED"), eq("THING"), eq(entityId), anyMap());
    }

    @Test
    void systemActionHasNoActor() {
        aspect.audit(joinPoint(), audited(), null);

        verify(auditService).record(isNull(), eq("THING_CREATED"), eq("THING"), isNull(), anyMap());
    }

    @Test
    void auditFailureDoesNotBreakBusinessOperation() {
        doThrow(new IllegalStateException("db down")).when(auditService)
                .record(any(), any(), any(), any(), anyMap());

        assertThatCode(() -> aspect.audit(joinPoint(), audited(), null)).doesNotThrowAnyException();
    }

    private static JoinPoint joinPoint() {
        JoinPoint joinPoint = mock(JoinPoint.class);
        MethodSignature signature = mock(MethodSignature.class);
        when(signature.getDeclaringType()).thenReturn(AuditAspectTest.class);
        when(signature.getName()).thenReturn("create");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getArgs()).thenReturn(new Object[]{});
        return joinPoint;
    }

    private static Audited audited() {
        return new Audited() {
            @Override
            public String action() {
                return "THING_CREATED";
            }

            @Override
            public String entityType() {
                return "THING";
            }

            @Override
            public Class<? extends java.lang.annotation.Annotation> annotationType() {
                return Audited.class;
            }
        };
    }

    public static class WithGetter {
        private final UUID id;

        WithGetter(UUID id) {
            this.id = id;
        }

        public UUID getId() {
            return id;
        }
    }

    public record WithRecordId(UUID id) {
    }
}
