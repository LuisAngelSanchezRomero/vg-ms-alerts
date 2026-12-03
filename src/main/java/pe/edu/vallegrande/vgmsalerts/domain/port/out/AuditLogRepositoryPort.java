package pe.edu.vallegrande.vgmsalerts.domain.port.out;

import pe.edu.vallegrande.vgmsalerts.domain.model.AuditLog;
import reactor.core.publisher.Mono;

public interface AuditLogRepositoryPort {
    Mono<AuditLog> record(AuditLog auditLog);
}
