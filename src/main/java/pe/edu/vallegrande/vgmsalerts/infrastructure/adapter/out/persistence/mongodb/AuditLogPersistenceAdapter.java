package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsalerts.domain.model.AuditLog;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.AuditLogRepositoryPort;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.document.AuditLogDocument;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.repository.AuditLogRepository;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class AuditLogPersistenceAdapter implements AuditLogRepositoryPort {

    private final AuditLogRepository auditLogRepository;

    @Override
    public Mono<AuditLog> record(AuditLog auditLog) {
        if (auditLog == null) {
            return Mono.empty();
        }
        Instant effectiveTimestamp = auditLog.getTimestamp() != null ? auditLog.getTimestamp() : Instant.now();
        AuditLogDocument doc = AuditLogDocument.builder()
                .id(auditLog.getId() != null ? auditLog.getId() : UUID.randomUUID().toString())
                .actorId(auditLog.getActorId() != null && !auditLog.getActorId().isBlank() ? auditLog.getActorId().trim() : "anonymous")
                .organizationId(auditLog.getOrganizationId() != null && !auditLog.getOrganizationId().isBlank() ? auditLog.getOrganizationId().trim() : null)
                .action(auditLog.getAction() != null ? auditLog.getAction().trim() : "ALERT_MUTATION")
                .resourceId(auditLog.getResourceId() != null ? auditLog.getResourceId().trim() : null)
                .result(auditLog.getResult() != null ? auditLog.getResult().trim().toUpperCase() : "SUCCESS")
                .details(auditLog.getDetails())
                .timestamp(effectiveTimestamp)
                .build();

        return auditLogRepository.save(doc)
                .map(saved -> {
                    auditLog.setId(saved.getId());
                    auditLog.setResult(saved.getResult());
                    auditLog.setTimestamp(saved.getTimestamp());
                    return auditLog;
                })
                .doOnError(e -> log.warn("[AUDIT LOG] Failed to persist audit record: action={} type={}",
                        auditLog.getAction(), e.getClass().getSimpleName()));
    }
}
