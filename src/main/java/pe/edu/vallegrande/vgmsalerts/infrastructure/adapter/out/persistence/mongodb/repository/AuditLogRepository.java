package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.repository;

import org.springframework.data.mongodb.repository.ReactiveMongoRepository;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.document.AuditLogDocument;

public interface AuditLogRepository extends ReactiveMongoRepository<AuditLogDocument, String> {
}
