package pe.edu.vallegrande.vgmsalerts.domain.port.out;

import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.model.Evidence;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

public interface IncidentClientPort {

    /** Linked incident, municipality ID (alert tenant) and UBIGEO. */
    record LinkedIncident(String id, String municipalityId, String ubigeo) {
    }

    Mono<LinkedIncident> processNewAlert(Alert alert, String token);

    Flux<String> findIncidentsByAlertId(String alertId, String token);

    Mono<Void> registerLateEvidence(String alertId, List<Evidence> evidences, String token);
}

