package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.repository;

import org.springframework.data.mongodb.repository.ReactiveMongoRepository;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.document.AlertDocument;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface AlertRepository extends ReactiveMongoRepository<AlertDocument, String> {

    Mono<AlertDocument> findByIdAndOrganizationId(String id, String organizationId);

    Mono<Void> deleteByIdAndOrganizationId(String id, String organizationId);

    Flux<AlertDocument> findByOrganizationId(String organizationId);

    Flux<AlertDocument> findByOrganizationIdAndReporterUserId(String organizationId, String reporterUserId);

    Flux<AlertDocument> findByOrganizationIdAndEmergencyType(String organizationId, String emergencyType);

    Flux<AlertDocument> findByOrganizationIdAndAlertStatus(String organizationId, String alertStatus);

    Flux<AlertDocument> findByOrganizationIdAndPriority(String organizationId, String priority);

    Mono<Long> countByOrganizationIdAndAlertStatus(String organizationId, String alertStatus);

    Flux<AlertDocument> findByReporterUserId(String reporterUserId);

    Flux<AlertDocument> findByEmergencyType(String emergencyType);

    Flux<AlertDocument> findByAlertStatus(String alertStatus);

    Flux<AlertDocument> findByPriority(String priority);

    Mono<Long> countByAlertStatus(String alertStatus);

    Mono<AlertDocument> findByOrganizationIdAndIdempotencyKey(String organizationId, String idempotencyKey);
}

