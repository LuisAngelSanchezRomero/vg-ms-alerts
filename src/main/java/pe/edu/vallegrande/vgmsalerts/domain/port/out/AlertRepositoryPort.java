package pe.edu.vallegrande.vgmsalerts.domain.port.out;

import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface AlertRepositoryPort {

    Mono<Alert> save(Alert alert);

    Mono<Alert> findById(String id);

    Mono<Alert> findByIdAndOrganizationId(String id, String organizationId);

    Flux<Alert> findAll();


    Mono<Void> deleteByIdAndOrganizationId(String id, String organizationId);

    Flux<Alert> findByReporterUserId(String reporterUserId);

    Flux<Alert> findByOrganizationIdAndReporterUserId(String organizationId, String reporterUserId);

    Flux<Alert> findByEmergencyType(String emergencyType);

    Flux<Alert> findByOrganizationIdAndEmergencyType(String organizationId, String emergencyType);

    Flux<Alert> findByStatus(String status);

    Flux<Alert> findByOrganizationIdAndStatus(String organizationId, String status);

    Flux<Alert> findByPriority(String priority);

    Flux<Alert> findByOrganizationIdAndPriority(String organizationId, String priority);

    Mono<Long> countByStatus(String status);

    Mono<Long> countByOrganizationIdAndStatus(String organizationId, String status);

    Flux<Alert> findByOrganizationId(String organizationId);

    Mono<Alert> findByOrganizationIdAndIdempotencyKey(String organizationId, String idempotencyKey);
}

