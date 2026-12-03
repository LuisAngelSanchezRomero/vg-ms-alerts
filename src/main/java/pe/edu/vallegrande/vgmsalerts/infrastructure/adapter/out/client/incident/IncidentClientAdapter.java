package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import pe.edu.vallegrande.vgmsalerts.domain.exception.UnauthorizedException;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.model.Evidence;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.IncidentClientPort;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.controller.AlertRest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.dto.IncidentDto;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.mapper.IncidentClientMapper;
import pe.edu.vallegrande.vgmsalerts.infrastructure.exception.custom.ClientCommunicationException;
import org.springframework.web.util.UriUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
public class IncidentClientAdapter implements IncidentClientPort {

    private final WebClient incidentWebClient;
    private final IncidentClientMapper incidentClientMapper;

    private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    private static String validateAndEncodeAlertId(String alertId) {
        if (alertId == null || !SAFE_ID_PATTERN.matcher(alertId.trim()).matches()) {
            throw new IllegalArgumentException("Identificador de alerta inválido o con formato no admitido");
        }
        return UriUtils.encodePathSegment(alertId.trim(), StandardCharsets.UTF_8);
    }

    @Value("${services.incidentes.url:http://localhost:9003}")
    private String incidentsUrl;

    @Override
    public Mono<LinkedIncident> processNewAlert(Alert alert, String token) {
        if (token == null || token.isBlank()) {
            return Mono.error(new UnauthorizedException("Token de autenticación requerido para comunicar con ms-incidentes"));
        }
        log.info("Sending alert to ms-incidentes: {}", AlertRest.redact(alert.getId()));

        Map<String, Object> body = incidentClientMapper.toIncidentPayload(alert);

        return incidentWebClient.post()
                .uri("/api/incidents/process-alert")
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .headers(headers -> headers.setBearerAuth(token.startsWith("Bearer ") ? token.substring(7) : token))
                .bodyValue(body)
                .retrieve()
                .onStatus(HttpStatusCode::isError, response -> {
                    log.error("Error HTTP al comunicar con ms-incidentes [operación: processNewAlert, alertId: {}, status: {}]",
                            AlertRest.redact(alert.getId()), response.statusCode().value());
                    if (response.statusCode().value() == 401 || response.statusCode().value() == 403) {
                        return response.releaseBody()
                                .then(Mono.error(new UnauthorizedException("No autorizado en servicio de incidentes")));
                    }
                    return response.releaseBody()
                            .then(Mono.error(new ClientCommunicationException("Error de comunicación con el servicio externo")));
                })
                .bodyToMono(IncidentDto.class)
                .map(dto -> new LinkedIncident(dto.getId(), dto.getMunicipalityId(), dto.getUbigeo()))
                .doOnSuccess(linkedIncident -> log.info("Incident created/linked"))
                .onErrorMap(e -> !(e instanceof ClientCommunicationException) && !(e instanceof UnauthorizedException),
                        e -> new ClientCommunicationException("Error de comunicación con el servicio externo", e))
                .doOnError(e -> log.error("Fallo de llamada externa a ms-incidentes en operación 'processNewAlert' error={}",
                        e.getClass().getSimpleName()));
    }

    @Override
    public Flux<String> findIncidentsByAlertId(String alertId, String token) {
        if (token == null || token.isBlank()) {
            return Flux.error(new UnauthorizedException("Token de autenticación requerido para comunicar con ms-incidentes"));
        }
        String safeAlertId = validateAndEncodeAlertId(alertId);
        return incidentWebClient.get()
                .uri("/api/incidents/alert/{alertId}", safeAlertId)
                .headers(headers -> headers.setBearerAuth(token.startsWith("Bearer ") ? token.substring(7) : token))
                .retrieve()
                .onStatus(HttpStatusCode::isError, response -> {
                    log.error("Error HTTP al consultar incidentes en ms-incidentes [operación: findIncidentsByAlertId, alertId: {}, status: {}]",
                            AlertRest.redact(alertId), response.statusCode().value());
                    if (response.statusCode().value() == 401 || response.statusCode().value() == 403) {
                        return response.releaseBody()
                                .then(Mono.error(new UnauthorizedException("No autorizado en servicio de incidentes")));
                    }
                    return response.releaseBody()
                            .then(Mono.error(new ClientCommunicationException("Error de comunicación con el servicio externo")));
                })
                .bodyToFlux(IncidentDto.class)
                .map(IncidentDto::getId)
                .onErrorMap(e -> !(e instanceof ClientCommunicationException) && !(e instanceof UnauthorizedException),
                        e -> new ClientCommunicationException("Error de comunicación con el servicio externo", e))
                .doOnError(e -> log.error("Fallo de llamada externa a ms-incidentes en operación 'findIncidentsByAlertId' error={}",
                        e.getClass().getSimpleName()));
    }

    @Override
    public Mono<Void> registerLateEvidence(String alertId, List<Evidence> evidences, String token) {
        if (token == null || token.isBlank()) {
            return Mono.error(new UnauthorizedException("Token de autenticación requerido para comunicar con ms-incidentes"));
        }
        String safeAlertId = validateAndEncodeAlertId(alertId);
        return incidentWebClient.post()
                .uri("/api/incidents/alert/{alertId}/evidence", safeAlertId)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .headers(headers -> headers.setBearerAuth(token.startsWith("Bearer ") ? token.substring(7) : token))
                .bodyValue(incidentClientMapper.toEvidenceDtoList(evidences))
                .retrieve()
                .onStatus(HttpStatusCode::isError, response -> {
                    log.error("Error HTTP al registrar evidencia en ms-incidentes [operación: registerLateEvidence, alertId: {}, status: {}]",
                            AlertRest.redact(alertId), response.statusCode().value());
                    if (response.statusCode().value() == 401 || response.statusCode().value() == 403) {
                        return response.releaseBody()
                                .then(Mono.error(new UnauthorizedException("No autorizado en servicio de incidentes")));
                    }
                    return response.releaseBody()
                            .then(Mono.error(new ClientCommunicationException("Error de comunicación con el servicio externo")));
                })
                .bodyToFlux(IncidentDto.class)
                .onErrorMap(e -> !(e instanceof ClientCommunicationException) && !(e instanceof UnauthorizedException),
                        e -> new ClientCommunicationException("Error de comunicación con el servicio externo", e))
                .doOnError(e -> log.error("Fallo de llamada externa a ms-incidentes en operación 'registerLateEvidence' error={}",
                        e.getClass().getSimpleName()))
                .then();
    }
}

