package pl.rbs.reservations.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository repository;
    private final Clock clock;

    @Transactional
    public void record(UUID actorId, String action, String entityType, UUID entityId, Map<String, Object> details) {
        repository.save(new AuditLog(clock.instant(), actorId, action, entityType, entityId, details));
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> search(AuditQuery query, Pageable pageable) {
        return repository.findAll(toSpecification(query), pageable);
    }

    static Specification<AuditLog> toSpecification(AuditQuery query) {
        Specification<AuditLog> spec = (root, cq, cb) -> cb.conjunction();
        if (query.action() != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("action"), query.action()));
        }
        if (query.entityType() != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("entityType"), query.entityType()));
        }
        if (query.entityId() != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("entityId"), query.entityId()));
        }
        if (query.actorId() != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("actorId"), query.actorId()));
        }
        if (query.from() != null) {
            spec = spec.and((root, cq, cb) -> cb.greaterThanOrEqualTo(root.get("occurredAt"), query.from()));
        }
        if (query.to() != null) {
            spec = spec.and((root, cq, cb) -> cb.lessThan(root.get("occurredAt"), query.to()));
        }
        return spec;
    }

    public record AuditQuery(String action, String entityType, UUID entityId, UUID actorId, Instant from,
                             Instant to) {
    }
}
