package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ServerWebExchange;
import pe.edu.vallegrande.vgmsalerts.domain.port.in.AlertUseCase;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.AddEvidenceRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.CreateAlertRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.UpdateAlertRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertCreatedResponse;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertDetailResponse;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertResponse;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.mapper.AlertDtoMapper;
import pe.edu.vallegrande.vgmsalerts.infrastructure.security.SecurityConfig;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Slf4j
@Validated
@RestController
@RequestMapping("/api/alerts")
@RequiredArgsConstructor
@Tag(name = "Alerts Client", description = "API for emergency alert management")
public class AlertRest {

    private final AlertUseCase alertUseCase;
    private final AlertDtoMapper alertDtoMapper;

    public static String redact(String value) {
        if (value == null || value.isBlank()) {
            return "-";
        }
        return value.length() <= 4 ? "***" : value.substring(0, 3) + "***" + value.substring(value.length() - 2);
    }

    @PostMapping
    @Operation(summary = "Create new alert", description = "Creates a new emergency alert")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Alert created successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid input data"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public Mono<ResponseEntity<AlertCreatedResponse>> createAlert(
            @Valid @RequestBody CreateAlertRequest request,
            @AuthenticationPrincipal Jwt jwt,
            ServerWebExchange exchange) {

        String mongoUserId = userId(jwt);
        String organizationId = extractOrganizationId(jwt, exchange);
        var alert = alertDtoMapper.toDomain(request, mongoUserId, organizationId);
        if (alert != null && (alert.getIdempotencyKey() == null || alert.getIdempotencyKey().isBlank()) && exchange != null) {
            String headerKey = exchange.getRequest().getHeaders().getFirst("X-Idempotency-Key");
            if (headerKey == null || headerKey.isBlank()) {
                headerKey = exchange.getRequest().getHeaders().getFirst("Idempotency-Key");
            }
            if (headerKey != null && !headerKey.isBlank()) {
                alert.setIdempotencyKey(headerKey.trim());
            }
        }

        String token = jwt != null ? jwt.getTokenValue() : null;
        log.info("Received request to create alert from user UID: {} in organization: {}",
                redact(mongoUserId), organizationId);

        return alertUseCase.createAlert(alert, token)
                .map(alertDtoMapper::toResponse)
                .map(res -> ResponseEntity.status(HttpStatus.CREATED)
                        .body(new AlertCreatedResponse(res, res.getIncidentId())));
    }

    public static String extractOrganizationId(Jwt jwt) {
        if (jwt != null) {
            String org = jwt.getClaimAsString("organization_id");
            if (org != null && !org.isBlank()) return org.trim();
            org = jwt.getClaimAsString("tenant_id");
            if (org != null && !org.isBlank()) return org.trim();
            org = jwt.getClaimAsString("eid");
            if (org != null && !org.isBlank()) return org.trim();
            org = jwt.getClaimAsString("mid");
            if (org != null && !org.isBlank()) return org.trim();
        }
        return null;
    }

    public static String extractOrganizationId(Jwt jwt, ServerWebExchange exchange) {
        // SEC-008: Derive tenant exclusively from signed JWT claims. Header X-Organization-Id is untrusted and rejected.
        return extractOrganizationId(jwt);
    }

    @GetMapping
    @Operation(summary = "Get all alerts", description = "Retrieves all alerts scoped to authenticated role/tenant")
    @ApiResponse(responseCode = "200", description = "List of alerts retrieved successfully")
    public Flux<AlertCreatedResponse> getAlerts(
            @AuthenticationPrincipal Jwt jwt,
            ServerWebExchange exchange) {
        List<String> roles = SecurityConfig.extractRolesFromJwt(jwt);
        String uid = userId(jwt);
        String token = jwt != null ? jwt.getTokenValue() : null;
        String entityType = jwt != null ? jwt.getClaimAsString("tipoEntidad") : null;
        String mid = extractOrganizationId(jwt, exchange);

        return alertUseCase.getAlerts(uid, entityType, mid, roles, token)
                .map(alertDtoMapper::toResponse)
                .map(a -> new AlertCreatedResponse(a, a.getIncidentId()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get alert by ID", description = "Retrieves a specific alert by its ID")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Alert found"),
            @ApiResponse(responseCode = "404", description = "Alert not found")
    })
    public Mono<ResponseEntity<AlertDetailResponse>> getAlertById(
            @PathVariable String id,
            @AuthenticationPrincipal Jwt jwt) {
        log.info("Received request to get alert by ID: {}", redact(id));

        String uid = userId(jwt);
        String org = extractOrganizationId(jwt, null);
        List<String> roles = SecurityConfig.extractRolesFromJwt(jwt);

        return alertUseCase.getAlertById(id, uid, org, roles)
                .map(alertDtoMapper::toDetailResponse)
                .map(ResponseEntity::ok)
                .defaultIfEmpty(ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update alert", description = "Updates an existing alert")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Alert updated successfully"),
            @ApiResponse(responseCode = "404", description = "Alert not found"),
            @ApiResponse(responseCode = "400", description = "Invalid input data")
    })
    public Mono<ResponseEntity<AlertResponse>> updateAlert(
            @PathVariable String id,
            @Valid @RequestBody UpdateAlertRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        String uid = userId(jwt);
        String org = extractOrganizationId(jwt, null);
        List<String> roles = SecurityConfig.extractRolesFromJwt(jwt);
        log.info("User UID: {} updating alert ID: {} in organization: {}", redact(uid), redact(id), org);

        var alert = alertDtoMapper.toDomain(request);
        return alertUseCase.updateAlert(id, alert, uid, org, roles)
                .map(alertDtoMapper::toResponse)
                .map(ResponseEntity::ok);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete alert", description = "Deletes an alert by its ID")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Alert deleted successfully"),
            @ApiResponse(responseCode = "404", description = "Alert not found")
    })
    public Mono<ResponseEntity<Void>> deleteAlert(
            @PathVariable String id,
            @AuthenticationPrincipal Jwt jwt) {

        log.warn("User UID: {} deleting alert ID: {}", redact(jwt != null ? jwt.getClaimAsString("uid") : "anonymous"), redact(id));
        return alertUseCase.deleteAlert(id, AlertRest.userId(jwt), AlertRest.extractOrganizationId(jwt, null), SecurityConfig.extractRolesFromJwt(jwt))
                .then(Mono.just(ResponseEntity.noContent().<Void>build()));
    }

    @GetMapping("/user/{reporterUserId}")
    @Operation(summary = "Get alerts by user", description = "Retrieves all alerts of a specific user")
    @ApiResponse(responseCode = "200", description = "User alerts retrieved successfully")
    public Flux<AlertCreatedResponse> getAlertsByUser(
            @Parameter(description = "Reporter user ID") @PathVariable String reporterUserId,
            @AuthenticationPrincipal Jwt jwt) {
        String token = jwt != null ? jwt.getTokenValue() : null;
        String uid = userId(jwt);
        String org = extractOrganizationId(jwt, null);
        List<String> roles = SecurityConfig.extractRolesFromJwt(jwt);
        log.info("Received request to get alerts for user: {}", redact(reporterUserId));

        return alertUseCase.getAlertsByUser(reporterUserId, uid, org, roles, token)
                .map(alertDtoMapper::toResponse)
                .map(a -> new AlertCreatedResponse(a, a.getIncidentId()));
    }

    @GetMapping("/type/{emergencyType}")
    @Operation(summary = "Get alerts by type", description = "Retrieves alerts filtered by emergency type")
    @ApiResponse(responseCode = "200", description = "Alerts retrieved successfully")
    public Flux<AlertResponse> getAlertsByType(
            @Pattern(regexp = "^(?i)(ACCIDENTE_TRANSITO|INCENDIO|SALUD|ROBO|VIOLENCIA|SEGURIDAD|DESASTRE_NATURAL|EMERGENCIA_MEDICA|EXPLOSION|PANICO|MEDICA|VIOLENCIA_GENERO|OTRO)$",
                    message = "Tipo de emergencia no admitido")
            @PathVariable String emergencyType,
            @AuthenticationPrincipal Jwt jwt,
            ServerWebExchange exchange) {

        String uid = userId(jwt);
        String entityType = jwt != null ? jwt.getClaimAsString("tipoEntidad") : null;
        String mid = extractOrganizationId(jwt, exchange);
        List<String> roles = SecurityConfig.extractRolesFromJwt(jwt);

        log.info("User UID: {} requesting alerts for type: {}", redact(uid), emergencyType);
        return alertUseCase.getAlertsByType(emergencyType, uid, entityType, mid, roles)
                .map(alertDtoMapper::toResponse);
    }

    @GetMapping("/status/{status}")
    @Operation(summary = "Get alerts by status", description = "Retrieves alerts filtered by status")
    @ApiResponse(responseCode = "200", description = "Alerts retrieved successfully")
    public Flux<AlertResponse> getAlertsByStatus(
            @Pattern(regexp = "^(?i)(PENDIENTE|EN_PROCESO|ATENDIDA|DESCARTADA|CANCELADA|RESUELTA|PENDING|IN_PROCESS|ATTENDED|DISCARDED|CANCELLED)$",
                    message = "Estado no admitido")
            @PathVariable String status,
            @AuthenticationPrincipal Jwt jwt,
            ServerWebExchange exchange) {

        String uid = userId(jwt);
        String entityType = jwt != null ? jwt.getClaimAsString("tipoEntidad") : null;
        String mid = extractOrganizationId(jwt, exchange);
        List<String> roles = SecurityConfig.extractRolesFromJwt(jwt);

        return alertUseCase.getAlertsByStatus(status, uid, entityType, mid, roles)
                .map(alertDtoMapper::toResponse);
    }

    @GetMapping("/priority/{priority}")
    @Operation(summary = "Get alerts by priority", description = "Retrieves alerts filtered by priority")
    @ApiResponse(responseCode = "200", description = "Alerts retrieved successfully")
    public Flux<AlertResponse> getAlertsByPriority(
            @Pattern(regexp = "^(?i)(BAJA|MEDIA|ALTA|CRITICA)$",
                    message = "Prioridad no admitida")
            @PathVariable String priority,
            @AuthenticationPrincipal Jwt jwt,
            ServerWebExchange exchange) {

        String entityType = jwt != null ? jwt.getClaimAsString("tipoEntidad") : null;
        String mid = extractOrganizationId(jwt, exchange);
        List<String> roles = SecurityConfig.extractRolesFromJwt(jwt);

        return alertUseCase.getAlertsByPriority(priority, entityType, mid, roles)
                .map(alertDtoMapper::toResponse);
    }

    @GetMapping("/stats/status/{status}")
    @Operation(summary = "Count alerts by status", description = "Counts alerts filtered by status")
    @ApiResponse(responseCode = "200", description = "Alert count retrieved successfully")
    public Mono<ResponseEntity<Long>> countAlertsByStatus(
            @PathVariable String status,
            @AuthenticationPrincipal Jwt jwt,
            ServerWebExchange exchange) {

        String entityType = jwt != null ? jwt.getClaimAsString("tipoEntidad") : null;
        String mid = extractOrganizationId(jwt, exchange);
        List<String> roles = SecurityConfig.extractRolesFromJwt(jwt);

        return alertUseCase.countAlertsByStatus(status, entityType, mid, roles)
                .map(ResponseEntity::ok);
    }

    @PatchMapping("/{id}/cancel")
    @Operation(summary = "Cancel alert", description = "The issuer citizen cancels their alert")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Alert cancelled successfully"),
            @ApiResponse(responseCode = "403", description = "Only owner can cancel alert"),
            @ApiResponse(responseCode = "404", description = "Alert not found"),
            @ApiResponse(responseCode = "409", description = "Alert is already cancelled or resolved")
    })
    public Mono<ResponseEntity<AlertResponse>> cancelAlert(
            @PathVariable String id,
            @AuthenticationPrincipal Jwt jwt) {

        String tokenUserId = userId(jwt);
        log.info("Citizen UID: {} requesting cancellation for alert ID: {}", redact(tokenUserId), redact(id));

        return alertUseCase.cancelAlert(id, tokenUserId, extractOrganizationId(jwt, null))
                .map(alertDtoMapper::toResponse)
                .map(ResponseEntity::ok);
    }

    @PatchMapping("/{id}/evidence")
    @Operation(summary = "Add evidences", description = "Appends evidence to an existing alert")
    public Mono<ResponseEntity<AlertResponse>> addEvidence(
            @PathVariable("id") String alertId,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AddEvidenceRequest request) {

        String tokenUserId = userId(jwt);
        String token = jwt != null ? jwt.getTokenValue() : null;

        return alertUseCase.addEvidence(alertId, tokenUserId, extractOrganizationId(jwt, null), alertDtoMapper.toDomainEvidences(request.getEvidence()), token)
                .map(alertDtoMapper::toResponse)
                .map(ResponseEntity::ok);
    }

    @PostMapping("/{id}/evidence")
    @Operation(summary = "Add evidence from an external service", description = "Adds evidence to an alert through the same authorization rules")
    public Mono<Void> addEvidenceFromExternal(
            @PathVariable String id,
            @Valid @RequestBody AddEvidenceRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return alertUseCase.addEvidence(id, userId(jwt), extractOrganizationId(jwt, null),
                alertDtoMapper.toDomainEvidences(request.getEvidence()), jwt != null ? jwt.getTokenValue() : null)
                .then();
    }

    public static String userId(Jwt jwt) {
        if (jwt == null) return null;
        for (String claim : List.of("uid", "user_id", "id", "sub")) {
            String value = jwt.getClaimAsString(claim);
            if (value != null && !value.isBlank()) return value.trim();
        }
        return null;
    }
}
