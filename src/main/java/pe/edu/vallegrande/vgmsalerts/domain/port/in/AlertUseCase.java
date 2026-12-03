package pe.edu.vallegrande.vgmsalerts.domain.port.in;

import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.model.Evidence;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

public interface AlertUseCase {

    Mono<Alert> createAlert(Alert alert, String token);

    Flux<Alert> getAlerts(String uid, String entityType, String municipalityId, List<String> roles, String token);

    Mono<Alert> getAlertById(String id, String tokenUserId, String organizationId, List<String> roles);

    Mono<String> getAlertReporterUserId(String id, String organizationId);

    Mono<Alert> updateAlert(String id, Alert alert, String tokenUserId, String organizationId, List<String> roles);

    Mono<Void> deleteAlert(String id, String actorId, String organizationId, List<String> roles);

    Flux<Alert> getAlertsByUser(String reporterUserId, String tokenUserId, String organizationId, List<String> roles, String token);

    Flux<Alert> getAlertsByEntityType(String entityType, String organizationId, List<String> roles, String token);

    Flux<Alert> getAlertsByType(String emergencyType, String uid, String entityType, String municipalityId, List<String> roles);

    Flux<Alert> getAlertsByType(String emergencyType, String uid, String entityType, List<String> roles);

    Flux<Alert> getAlertsByStatus(String status, String uid, String entityType, String municipalityId, List<String> roles);

    Flux<Alert> getAlertsByStatus(String status, String uid, String entityType, List<String> roles);

    Flux<Alert> getAlertsByPriority(String priority, String entityType, String municipalityId, List<String> roles);

    Flux<Alert> getAlertsByPriority(String priority, String entityType, List<String> roles);

    Mono<Long> countAlertsByStatus(String status, String entityType, String municipalityId, List<String> roles);

    Mono<Long> countAlertsByStatus(String status, String entityType, List<String> roles);

    Mono<Alert> cancelAlert(String alertId, String tokenUserId, String organizationId);

    Mono<Alert> addEvidence(String alertId, String tokenUserId, String organizationId, List<Evidence> newEvidences, String token);

}

