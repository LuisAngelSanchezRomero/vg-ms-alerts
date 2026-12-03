package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.AlertRepositoryPort;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.mapper.AlertPersistenceMapper;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.repository.AlertRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Component
@RequiredArgsConstructor
public class AlertPersistenceAdapter implements AlertRepositoryPort {

    private final AlertRepository alertRepository;
    private final AlertPersistenceMapper alertPersistenceMapper;

    @Override
    public Mono<Alert> save(Alert alert) {
        return alertRepository.save(alertPersistenceMapper.toDocument(alert))
                .map(alertPersistenceMapper::toDomain);
    }

    @Override
    public Mono<Alert> findById(String id) {
        return alertRepository.findById(id)
                .map(alertPersistenceMapper::toDomain);
    }

    @Override
    public Mono<Alert> findByIdAndOrganizationId(String id, String organizationId) {
        return alertRepository.findByIdAndOrganizationId(id, organizationId).map(alertPersistenceMapper::toDomain);
    }

    @Override
    public Flux<Alert> findAll() {
        return alertRepository.findAll()
                .map(alertPersistenceMapper::toDomain);
    }


    @Override
    public Mono<Void> deleteByIdAndOrganizationId(String id, String organizationId) {
        return alertRepository.deleteByIdAndOrganizationId(id, organizationId);
    }

    @Override
    public Flux<Alert> findByReporterUserId(String reporterUserId) {
        return alertRepository.findByReporterUserId(reporterUserId)
                .map(alertPersistenceMapper::toDomain);
    }

    @Override
    public Flux<Alert> findByOrganizationIdAndReporterUserId(String organizationId, String reporterUserId) {
        return alertRepository.findByOrganizationIdAndReporterUserId(organizationId, reporterUserId)
                .map(alertPersistenceMapper::toDomain);
    }

    @Override
    public Flux<Alert> findByEmergencyType(String emergencyType) {
        return alertRepository.findByEmergencyType(emergencyType)
                .map(alertPersistenceMapper::toDomain);
    }

    @Override
    public Flux<Alert> findByOrganizationIdAndEmergencyType(String organizationId, String emergencyType) {
        return alertRepository.findByOrganizationIdAndEmergencyType(organizationId, emergencyType)
                .map(alertPersistenceMapper::toDomain);
    }

    @Override
    public Flux<Alert> findByStatus(String status) {
        return alertRepository.findByAlertStatus(status)
                .map(alertPersistenceMapper::toDomain);
    }

    @Override
    public Flux<Alert> findByPriority(String priority) {
        return alertRepository.findByPriority(priority)
                .map(alertPersistenceMapper::toDomain);
    }

    @Override
    public Flux<Alert> findByOrganizationIdAndPriority(String organizationId, String priority) {
        return alertRepository.findByOrganizationIdAndPriority(organizationId, priority)
                .map(alertPersistenceMapper::toDomain);
    }

    @Override
    public Mono<Long> countByStatus(String status) {
        return alertRepository.countByAlertStatus(status);
    }

    @Override
    public Mono<Long> countByOrganizationIdAndStatus(String organizationId, String status) {
        return alertRepository.countByOrganizationIdAndAlertStatus(organizationId, status);
    }

    @Override
    public Flux<Alert> findByOrganizationId(String organizationId) {
        return alertRepository.findByOrganizationId(organizationId)
                .map(alertPersistenceMapper::toDomain);
    }

    @Override
    public Flux<Alert> findByOrganizationIdAndStatus(String organizationId, String status) {
        return alertRepository.findByOrganizationIdAndAlertStatus(organizationId, status)
                .map(alertPersistenceMapper::toDomain);
    }

    @Override
    public Mono<Alert> findByOrganizationIdAndIdempotencyKey(String organizationId, String idempotencyKey) {
        return alertRepository.findByOrganizationIdAndIdempotencyKey(organizationId, idempotencyKey)
                .map(alertPersistenceMapper::toDomain);
    }
}

