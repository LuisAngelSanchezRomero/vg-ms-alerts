package pe.edu.vallegrande.vgmsalerts.application.usecase;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsalerts.application.mapper.AlertApplicationMapper;
import pe.edu.vallegrande.vgmsalerts.domain.exception.ResourceNotFoundException;
import pe.edu.vallegrande.vgmsalerts.domain.exception.AuthenticationException;
import pe.edu.vallegrande.vgmsalerts.domain.exception.UnauthorizedException;
import pe.edu.vallegrande.vgmsalerts.domain.exception.ValidationException;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.model.Evidence;
import pe.edu.vallegrande.vgmsalerts.domain.port.in.AlertUseCase;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.AlertRepositoryPort;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.IncidentClientPort;
import pe.edu.vallegrande.vgmsalerts.domain.vo.Status;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import pe.edu.vallegrande.vgmsalerts.application.dto.response.AlertAuditSummaryResponse;
import pe.edu.vallegrande.vgmsalerts.domain.model.AuditLog;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.AuditLogRepositoryPort;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
public class AlertService implements AlertUseCase {

    private static final int SHORT_CODE_LENGTH = 5;
    private static final long IDEMPOTENCY_WINDOW_SECONDS = 120;

    private final AlertRepositoryPort alertRepositoryPort;
    private final IncidentClientPort incidentClientPort;
    private final AlertApplicationMapper applicationMapper;
    private final AuditLogRepositoryPort auditLogRepositoryPort;

    @org.springframework.beans.factory.annotation.Autowired
    public AlertService(AlertRepositoryPort alertRepositoryPort,
                        IncidentClientPort incidentClientPort,
                        @org.springframework.beans.factory.annotation.Autowired(required = false) AuditLogRepositoryPort auditLogRepositoryPort) {
        this(alertRepositoryPort, incidentClientPort, new AlertApplicationMapper(), auditLogRepositoryPort);
    }

    public AlertService(AlertRepositoryPort alertRepositoryPort,
                        IncidentClientPort incidentClientPort,
                        AlertApplicationMapper applicationMapper,
                        AuditLogRepositoryPort auditLogRepositoryPort) {
        this.alertRepositoryPort = java.util.Objects.requireNonNull(alertRepositoryPort, "alertRepositoryPort is required");
        this.incidentClientPort = incidentClientPort;
        this.applicationMapper = applicationMapper != null ? applicationMapper : new AlertApplicationMapper();
        this.auditLogRepositoryPort = java.util.Objects.requireNonNull(auditLogRepositoryPort, "auditLogRepositoryPort is required");
    }

    private Mono<AlertAuditSummaryResponse> recordAudit(
            String actorId,
            String organizationId,
            String action,
            String resourceId,
            String result,
            String details) {
        // SEC-018: Limitar detalles de auditoría para evitar filtración de información interna
        String safeDetails = sanitizeAuditDetails(details);
        AuditLog auditLog = applicationMapper.toAuditLog(actorId, organizationId, action, resourceId, result, safeDetails);
        return auditLogRepositoryPort.record(auditLog)
                .onErrorResume(e -> {
                    // SEC-019: Durable fallback when persistence fails
                    log.error("AUDIT_DURABLE_FALLBACK: actor={} org={} action={} resource={} result={} error={}",
                            redact(actorId), redact(organizationId), action, redact(resourceId), result, e.getClass().getSimpleName());
                    return Mono.just(auditLog);
                })
                .map(applicationMapper::toAuditSummary)
                .defaultIfEmpty(applicationMapper.toAuditSummary(auditLog))
                .doOnSuccess(summary -> {
                    if (summary != null) {
                        log.info("AUDIT event: action={} alertId={} actorId={} orgId={} result={}",
                                summary.action(), redact(summary.alertId()), redact(summary.actorId()),
                                redact(summary.organizationId()), summary.result());
                    }
                });
    }

    private static String sanitizeAuditDetails(String details) {
        if (details == null || details.isBlank()) return "N/A";
        // SEC-018: Eliminar nombres de clase de excepción interna que puedan filtrar estructura
        return details.replaceAll("\\w+(Exception|Error|Document|Repository|Adapter|Service)\\b", "[error interno]")
                .replaceAll("\\b[0-9a-fA-F]{24}\\b", "[id]");
    }

    private static String redact(String value) {
        if (value == null || value.isBlank()) {
            return "-";
        }
        return value.length() <= 4 ? "***" : value.substring(0, 3) + "***" + value.substring(value.length() - 2);
    }

    @Override
    public Mono<Alert> createAlert(Alert alert, String token) {
        if (alert == null || alert.getReporterUserId() == null || alert.getReporterUserId().isBlank()) {
            return Mono.error(new AuthenticationException("Identidad requerida"));
        }
        // SEC-011: Require valid authentication credential before performing protected mutations and inter-service calls
        if (token == null || token.isBlank()) {
            return Mono.error(new AuthenticationException("Token de autenticación requerido"));
        }
        log.info("Creating new alert for user: {}", redact(alert.getReporterUserId()));

        if (alert.getLocation() == null) {
            return Mono.error(new ValidationException("La ubicación es obligatoria"));
        }

        if (alert.getCode() == null || alert.getCode().isBlank()) {
            String year = String.valueOf(LocalDateTime.now().getYear());
            String shortId = UUID.randomUUID().toString().substring(0, SHORT_CODE_LENGTH).toUpperCase(Locale.ROOT);
            alert.setCode("ALR-" + year + "-" + shortId);
        }
        // SEC-021: Tenant and UBIGEO must never come from client payload.
        // Belonging is derived exclusively from authenticated context or the validated incident.
        if (alert.getOrganizationId() != null && !alert.getOrganizationId().isBlank()) {
            alert.setMunicipalityId(alert.getOrganizationId());
        } else {
            // SEC-021: Rechazar creación sin tenant institucional autenticado.
            // La organización debe derivarse del JWT; sin ella no se puede garantizar el aislamiento.
            return Mono.error(new UnauthorizedException("Organización requerida para registrar una alerta"));
        }
        alert.setUbigeo(null);

        if (alert.getCreatedAt() == null) {
            alert.setCreatedAt(Instant.now());
        }
        alert.setUpdatedAt(Instant.now());
        if (alert.getStatus() == null || alert.getStatus().isBlank()) {
            alert.setStatus("PENDIENTE");
        }
        if (alert.getRecordStatus() == null) {
            alert.setRecordStatus(Status.ACTIVE);
        }

        if (alert.getEvidence() != null) {
            alert.getEvidence().forEach(evidence -> {
                if (evidence.getCreatedAt() == null) {
                    evidence.setCreatedAt(Instant.now());
                }
            });
        }

        String effectiveKey = resolveIdempotencyKey(alert);
        alert.setIdempotencyKey(effectiveKey);

        String tenantOrg = alert.getOrganizationId();
        Mono<Alert> lookupMono = (tenantOrg != null && !tenantOrg.isBlank())
                ? alertRepositoryPort.findByOrganizationIdAndIdempotencyKey(tenantOrg, effectiveKey)
                : Mono.empty();
        if (lookupMono == null) {
            lookupMono = Mono.empty();
        }

        return lookupMono
                .flatMap(existingAlert -> {
                    log.info("Idempotent request detected for key {}. Returning existing alert {}",
                            redact(effectiveKey), redact(existingAlert.getId()));
                    return linkIncident(existingAlert, token);
                })
                .switchIfEmpty(Mono.defer(() ->
                        alertRepositoryPort.save(alert)
                                .onErrorResume(org.springframework.dao.DuplicateKeyException.class, ex -> {
                                    log.warn("Concurrent insert collision for idempotency key {}. Recovering existing alert.", redact(effectiveKey));
                                    String orgId = alert.getOrganizationId();
                                    Mono<Alert> recovered = (orgId != null && !orgId.isBlank())
                                            ? alertRepositoryPort.findByOrganizationIdAndIdempotencyKey(orgId, effectiveKey)
                                            : Mono.empty();
                                    return (recovered != null ? recovered : Mono.<Alert>empty())
                                            .switchIfEmpty(Mono.error(ex));
                                })
                                .flatMap(savedAlert -> linkIncident(savedAlert, token))
                ))
                .flatMap(savedAlert ->
                        recordAudit(savedAlert.getReporterUserId(), savedAlert.getOrganizationId(),
                                "ALERT_CREATED", savedAlert.getId(), "SUCCESS", "Alert created successfully")
                                .thenReturn(savedAlert)
                )
                .onErrorResume(error ->
                        recordAudit(alert != null ? alert.getReporterUserId() : null,
                                alert != null ? alert.getOrganizationId() : null,
                                "ALERT_CREATED", alert != null ? alert.getId() : "NEW",
                                "FAILED", "Alert creation failed: " + error.getClass().getSimpleName())
                                .then(Mono.error(error))
                )
                .doOnSuccess(response -> {
                    if (response != null) {
                        log.info("Alert created with ID: {} linked to incident: {}",
                                redact(response.getId()), redact(response.getIncidentId()));
                    }
                });
    }

    private String resolveIdempotencyKey(Alert alert) {
        if (alert.getIdempotencyKey() != null && !alert.getIdempotencyKey().isBlank()) {
            return alert.getIdempotencyKey().trim();
        }
        // Deduplication bucket: reporter + emergencyType + rounded coordinates + 120s window
        long timeBucket = Instant.now().getEpochSecond() / IDEMPOTENCY_WINDOW_SECONDS;
        String latStr = alert.getLocation() != null && alert.getLocation().getLatitude() != null
                ? String.format(Locale.ROOT, "%.4f", alert.getLocation().getLatitude()) : "0";
        String lonStr = alert.getLocation() != null && alert.getLocation().getLongitude() != null
                ? String.format(Locale.ROOT, "%.4f", alert.getLocation().getLongitude()) : "0";
        return "AUTO:" + alert.getReporterUserId() + ":" + alert.getEmergencyType() + ":" + latStr + ":" + lonStr + ":" + timeBucket;
    }

    private Mono<Alert> linkIncident(Alert alert, String token) {
        if (alert.getIncidentId() != null && !alert.getIncidentId().isBlank()) {
            return Mono.just(alert);
        }
        return incidentClientPort.processNewAlert(alert, token)
                .flatMap(linkedIncident -> {
                    boolean modified = false;
                    if (linkedIncident.id() != null && !linkedIncident.id().isBlank()
                            && !linkedIncident.id().equals(alert.getIncidentId())) {
                        alert.setIncidentId(linkedIncident.id());
                        modified = true;
                    }
                    if (linkedIncident.municipalityId() != null && !linkedIncident.municipalityId().isBlank()) {
                        if (!linkedIncident.municipalityId().equals(alert.getMunicipalityId())) {
                            alert.setMunicipalityId(linkedIncident.municipalityId());
                            modified = true;
                        }
                        if (alert.getOrganizationId() == null || alert.getOrganizationId().isBlank()) {
                            alert.setOrganizationId(linkedIncident.municipalityId());
                            modified = true;
                        }
                        if (linkedIncident.ubigeo() != null && !linkedIncident.ubigeo().equals(alert.getUbigeo())) {
                            alert.setUbigeo(linkedIncident.ubigeo());
                            modified = true;
                        }
                    }
                    return modified ? alertRepositoryPort.save(alert) : Mono.just(alert);
                })
                .defaultIfEmpty(alert)
                .onErrorResume(error -> {
                    if (error instanceof UnauthorizedException) {
                        return Mono.error(error);
                    }
                    log.warn("Alert {} saved, but could not notify ms-incidentes error={}",
                            redact(alert.getId()), error.getClass().getSimpleName());
                    return Mono.just(alert);
                });
    }

    private static boolean isStaffRole(List<String> roles) {
        return roles != null && roles.stream().anyMatch(
                List.of("OPERADOR_ENTIDAD", "ANALISTA", "ENTIDAD_ADMIN", "MUNICIPALIDAD_ADMIN")::contains);
    }

    @Override
    public Mono<Alert> getAlertById(String id, String tokenUserId, String organizationId, List<String> roles) {
        log.info("Finding alert by ID with authorization: {}", redact(id));
        boolean isAdmin = roles != null && roles.contains("SUPER_ADMIN");
        boolean isStaff = isStaffRole(roles);
        boolean hasOrg = organizationId != null && !organizationId.isBlank();
        if (!isAdmin && isStaff && !hasOrg) {
            return Mono.error(new UnauthorizedException("Organización requerida"));
        }
        if (!isAdmin && !isStaff && (tokenUserId == null || tokenUserId.isBlank())) {
            return Mono.error(new AuthenticationException("Identidad requerida"));
        }
        return (hasOrg ? alertRepositoryPort.findByIdAndOrganizationId(id, organizationId)
                : alertRepositoryPort.findById(id))
                .switchIfEmpty(Mono.error(new ResourceNotFoundException("Alerta no encontrada")))
                .flatMap(alert -> {
                    boolean isSameOrg = hasOrg && organizationId.equals(alert.getOrganizationId());
                    boolean isOwner = tokenUserId != null && tokenUserId.equals(alert.getReporterUserId());

                    if (!isAdmin && hasOrg && !isSameOrg) {
                        return Mono.error(new ResourceNotFoundException("Alerta no encontrada"));
                    }
                    boolean allowed = isAdmin
                            || (isStaff && isSameOrg)
                            || (!isStaff && isOwner && (!hasOrg || isSameOrg));
                    if (!allowed) {
                        // SEC-010 / SEC-017: Non-owner/visibility rejections return 404 to avoid leaking existence
                        return Mono.error(new ResourceNotFoundException("Alerta no encontrada"));
                    }
                    return Mono.just(alert);
                });
    }

    @Override
    public Mono<String> getAlertReporterUserId(String id, String organizationId) {
        // STD-876: Validación de formato del identificador en el caso de uso (no en el adaptador de entrada)
        if (id == null || !id.matches("^[a-zA-Z0-9_-]{1,64}$")) {
            return Mono.error(new ValidationException("Identificador de alerta inválido"));
        }
        if (organizationId == null || organizationId.isBlank()) {
            return Mono.error(new UnauthorizedException("Organización requerida"));
        }
        return alertRepositoryPort.findByIdAndOrganizationId(id, organizationId).map(Alert::getReporterUserId);
    }

    @Override
    public Mono<Alert> updateAlert(String id, Alert alert, String tokenUserId, String organizationId, List<String> roles) {
        log.info("Updating alert ID: {}", redact(id));
        boolean isAdmin = roles != null && roles.contains("SUPER_ADMIN");
        boolean isStaff = isStaffRole(roles);
        boolean hasOrg = organizationId != null && !organizationId.isBlank();
        // SEC-009-B: Institutional mutations strictly require tenant context
        if (!hasOrg && !isAdmin) {
            return Mono.error(new UnauthorizedException("Organización requerida"));
        }
        if (tokenUserId == null || tokenUserId.isBlank()) {
            return Mono.error(new AuthenticationException("Identidad requerida"));
        }

        Mono<Alert> findMono = hasOrg
                ? alertRepositoryPort.findByIdAndOrganizationId(id, organizationId)
                : alertRepositoryPort.findById(id);

        return findMono
                .switchIfEmpty(Mono.error(new ResourceNotFoundException("Alerta no encontrada")))
                .flatMap(existingAlert -> {
                    boolean isOperator = roles != null && (roles.contains("OPERADOR_ENTIDAD") || roles.contains("MUNICIPALIDAD_ADMIN") || roles.contains("ENTIDAD_ADMIN"));
                    boolean isSameOrg = hasOrg && organizationId.equals(existingAlert.getOrganizationId());

                    if (hasOrg && !isSameOrg && !isAdmin) {
                        return Mono.error(new ResourceNotFoundException("Alerta no encontrada"));
                    }
                    if (!isAdmin && !(isSameOrg && isOperator)) {
                        return Mono.error(new UnauthorizedException("No autorizado para modificar esta alerta"));
                    }

                    // SEC-021: Preserve immutable institutional context, reporter identity, tracking code and creation metadata
                    String fixedReporter = existingAlert.getReporterUserId();
                    String fixedOrg = existingAlert.getOrganizationId();
                    String fixedMuni = existingAlert.getMunicipalityId();
                    String fixedCode = existingAlert.getCode();
                    Instant fixedCreatedAt = existingAlert.getCreatedAt();
                    String fixedIdempotencyKey = existingAlert.getIdempotencyKey();

                    if (alert.getEmergencyType() != null) existingAlert.setEmergencyType(alert.getEmergencyType());
                    if (alert.getLocation() != null) existingAlert.setLocation(alert.getLocation());
                    if (alert.getStatus() != null) existingAlert.setStatus(alert.getStatus());
                    if (alert.getPriority() != null) existingAlert.setPriority(alert.getPriority());
                    if (alert.getEvidence() != null) existingAlert.setEvidence(alert.getEvidence());
                    if (alert.getRecordStatus() != null) existingAlert.setRecordStatus(alert.getRecordStatus());

                    existingAlert.setReporterUserId(fixedReporter);
                    existingAlert.setOrganizationId(fixedOrg);
                    existingAlert.setMunicipalityId(fixedMuni);
                    existingAlert.setCode(fixedCode);
                    existingAlert.setCreatedAt(fixedCreatedAt);
                    existingAlert.setIdempotencyKey(fixedIdempotencyKey);
                    existingAlert.setUpdatedAt(Instant.now());

                    return alertRepositoryPort.save(existingAlert);
                })
                .flatMap(savedAlert ->
                        recordAudit(tokenUserId, savedAlert.getOrganizationId(),
                                "ALERT_UPDATED", savedAlert.getId(), "SUCCESS", "Alert updated successfully")
                                .thenReturn(savedAlert)
                )
                .onErrorResume(error ->
                        recordAudit(tokenUserId, organizationId,
                                "ALERT_UPDATED", id, "FAILED", "Alert update failed: " + error.getClass().getSimpleName())
                                .then(Mono.error(error))
                );
    }

    @Override
    public Mono<Void> deleteAlert(String id, String actorId, String organizationId, List<String> roles) {
        if (actorId == null || actorId.isBlank() || roles == null || !roles.contains("SUPER_ADMIN")) {
            return recordAudit(actorId, organizationId, "ALERT_DELETED", id, "FAILED", "Unauthorized deletion attempt")
                    .then(Mono.error(new UnauthorizedException("No autorizado")));
        }
        if (organizationId == null || organizationId.isBlank()) {
            return recordAudit(actorId, organizationId, "ALERT_DELETED", id, "FAILED", "Organization required for deletion")
                    .then(Mono.error(new UnauthorizedException("Organización requerida")));
        }
        return alertRepositoryPort.findByIdAndOrganizationId(id, organizationId)
                .switchIfEmpty(Mono.error(new ResourceNotFoundException("Alerta no encontrada")))
                .flatMap(alert -> alertRepositoryPort.deleteByIdAndOrganizationId(id, organizationId))
                .then(recordAudit(actorId, organizationId, "ALERT_DELETED", id, "SUCCESS", "Alert deleted successfully"))
                .then()
                .onErrorResume(error ->
                        recordAudit(actorId, organizationId, "ALERT_DELETED", id, "FAILED", "Alert deletion failed: " + error.getClass().getSimpleName())
                                .then(Mono.error(error))
                );
    }

    @Override
    public Flux<Alert> getAlertsByUser(String reporterUserId, String tokenUserId, String organizationId, List<String> roles, String token) {
        log.info("Retrieving alerts by user with authorization: {}", redact(reporterUserId));
        boolean isAdmin = roles != null && roles.contains("SUPER_ADMIN");
        boolean isOwner = tokenUserId != null && tokenUserId.equals(reporterUserId);

        if (!isAdmin && !isOwner) {
            return Flux.error(new UnauthorizedException("Acceso denegado"));
        }

        if (organizationId == null || organizationId.isBlank()) {
            return addIncidentIds(alertRepositoryPort.findByReporterUserId(reporterUserId), token);
        }
        return addIncidentIds(
                alertRepositoryPort.findByOrganizationIdAndReporterUserId(organizationId, reporterUserId), token);
    }

    @Override
    public Flux<Alert> getAlerts(String uid, String entityType, String municipalityId, List<String> roles, String token) {
        var filterRequest = applicationMapper.toFilterRequest(uid, entityType, municipalityId, roles, 50, 50);
        boolean isSuperAdmin = filterRequest.roles().contains("SUPER_ADMIN") || filterRequest.roles().contains("ROLE_SUPER_ADMIN");
        boolean isStaff = isStaffRole(roles);
        boolean hasMunicipality = municipalityId != null && !municipalityId.isBlank();

        // SEC-007: Restrict administrative and staff reading to the tenant.
        // SUPER_ADMIN and staff roles are not permitted to execute un-scoped global findAll() across all institutional records.
        if ((isSuperAdmin || isStaff) && !hasMunicipality) {
            return Flux.error(new UnauthorizedException("Organización requerida"));
        }

        if (!hasMunicipality) {
            if (uid == null || uid.isBlank()) {
                return Flux.error(new UnauthorizedException("Identidad requerida"));
            }
            return addIncidentIds(alertRepositoryPort.findByReporterUserId(uid), token);
        }

        boolean isMunicipalStaff = roles != null
                && (roles.contains("MUNICIPALIDAD_ADMIN") || roles.contains("ANALISTA"));
        boolean isOperator = entityType != null && roles != null
                && (roles.contains("OPERADOR_ENTIDAD") || roles.contains("ANALISTA") || roles.contains("ENTIDAD_ADMIN"));

        Flux<Alert> alerts = alertRepositoryPort.findByOrganizationId(municipalityId);
        if (isOperator) {
            alerts = alerts.filter(a -> mapEntityTypeToEmergencyTypes(entityType).contains(a.getEmergencyType()));
        } else if (!isSuperAdmin && !isMunicipalStaff) {
            if (uid == null || uid.isBlank()) return Flux.error(new UnauthorizedException("Identidad requerida"));
            alerts = alerts.filter(a -> uid.equals(a.getReporterUserId()));
        }
        return addIncidentIds(alerts, token);
    }

    @Override
    public Flux<Alert> getAlertsByEntityType(String entityType, String organizationId, List<String> roles, String token) {
        log.info("Filtering alerts for entity type: {}", entityType);
        boolean isSuperAdmin = roles != null && roles.contains("SUPER_ADMIN");
        boolean canReadEntityAlerts = roles != null && roles.stream().anyMatch(
                List.of("OPERADOR_ENTIDAD", "ANALISTA", "ENTIDAD_ADMIN", "MUNICIPALIDAD_ADMIN")::contains);
        if (!isSuperAdmin && !canReadEntityAlerts) {
            return Flux.error(new UnauthorizedException("Acceso denegado"));
        }
        if (organizationId == null || organizationId.isBlank()) {
            return Flux.error(new UnauthorizedException("Organización requerida"));
        }
        List<String> emergencyTypes = mapEntityTypeToEmergencyTypes(entityType);
        Flux<Alert> alerts = alertRepositoryPort.findByOrganizationId(organizationId);
        return addIncidentIds(alerts.filter(alert -> emergencyTypes.contains(alert.getEmergencyType())), token);
    }

    @Override
    public Flux<Alert> getAlertsByType(String emergencyType, String uid, String entityType, String municipalityId, List<String> roles) {
        boolean isSuperAdmin = roles != null && roles.contains("SUPER_ADMIN");
        boolean isStaff = isStaffRole(roles);
        boolean hasMunicipality = municipalityId != null && !municipalityId.isBlank();
        if (!isSuperAdmin && isStaff && !hasMunicipality) {
            return Flux.error(new UnauthorizedException("Organización requerida"));
        }
        if (!isSuperAdmin && !isStaff && !hasMunicipality) {
            if (uid == null || uid.isBlank()) {
                return Flux.error(new UnauthorizedException("Identidad requerida"));
            }
            return alertRepositoryPort.findByReporterUserId(uid)
                    .filter(a -> emergencyType != null && emergencyType.equalsIgnoreCase(a.getEmergencyType()));
        }
        boolean isMunicipalStaff = hasMunicipality && roles != null
                && (roles.contains("MUNICIPALIDAD_ADMIN") || roles.contains("ANALISTA"));
        boolean isOperator = roles != null && (roles.contains("OPERADOR_ENTIDAD") || roles.contains("ANALISTA"));

        Flux<Alert> alerts;
        if (isSuperAdmin && !hasMunicipality) {
            alerts = alertRepositoryPort.findByEmergencyType(emergencyType);
        } else if (hasMunicipality) {
            alerts = alertRepositoryPort.findByOrganizationIdAndEmergencyType(municipalityId, emergencyType);
        } else {
            return Flux.error(new UnauthorizedException("Organización requerida"));
        }
        if (!isSuperAdmin && !isMunicipalStaff && isOperator) {
            if (entityType != null) {
                List<String> allowed = mapEntityTypeToEmergencyTypes(entityType);
                if (!allowed.contains(emergencyType)) {
                    return Flux.empty();
                }
            } else {
                alerts = alerts.filter(a -> a.getReporterUserId() != null && a.getReporterUserId().equals(uid));
            }
        } else if (!isSuperAdmin && !isMunicipalStaff && !isOperator) {
            alerts = alerts.filter(a -> a.getReporterUserId() != null && a.getReporterUserId().equals(uid));
        }

        return alerts;
    }

    @Override
    public Flux<Alert> getAlertsByType(String emergencyType, String uid, String entityType, List<String> roles) {
        return getAlertsByType(emergencyType, uid, entityType, null, roles);
    }

    @Override
    public Flux<Alert> getAlertsByStatus(String status, String uid, String entityType, String municipalityId, List<String> roles) {
        boolean isSuperAdmin = roles != null && roles.contains("SUPER_ADMIN");
        boolean isStaff = isStaffRole(roles);
        boolean hasMunicipality = municipalityId != null && !municipalityId.isBlank();
        if (!isSuperAdmin && isStaff && !hasMunicipality) {
            return Flux.error(new UnauthorizedException("Organización requerida"));
        }
        if (!isSuperAdmin && !isStaff && !hasMunicipality) {
            if (uid == null || uid.isBlank()) {
                return Flux.error(new UnauthorizedException("Identidad requerida"));
            }
            return alertRepositoryPort.findByReporterUserId(uid)
                    .filter(a -> status != null && status.equalsIgnoreCase(a.getStatus()));
        }
        boolean isMunicipalStaff = hasMunicipality && roles != null
                && (roles.contains("MUNICIPALIDAD_ADMIN") || roles.contains("ANALISTA"));
        boolean isOperator = roles != null && (roles.contains("OPERADOR_ENTIDAD") || roles.contains("ANALISTA"));

        Flux<Alert> alerts;
        if (isSuperAdmin && !hasMunicipality) {
            alerts = alertRepositoryPort.findByStatus(status);
        } else if (hasMunicipality) {
            alerts = alertRepositoryPort.findByOrganizationIdAndStatus(municipalityId, status);
        } else {
            return Flux.error(new UnauthorizedException("Organización requerida"));
        }
        if (!isSuperAdmin && !isMunicipalStaff && isOperator) {
            if (entityType != null) {
                List<String> allowed = mapEntityTypeToEmergencyTypes(entityType);
                alerts = alerts.filter(a -> allowed.contains(a.getEmergencyType()));
            } else {
                alerts = alerts.filter(a -> a.getReporterUserId() != null && a.getReporterUserId().equals(uid));
            }
        } else if (!isSuperAdmin && !isMunicipalStaff && !isOperator) {
            alerts = alerts.filter(a -> a.getReporterUserId() != null && a.getReporterUserId().equals(uid));
        }

        return alerts;
    }

    @Override
    public Flux<Alert> getAlertsByStatus(String status, String uid, String entityType, List<String> roles) {
        return getAlertsByStatus(status, uid, entityType, null, roles);
    }

    @Override
    public Flux<Alert> getAlertsByPriority(String priority, String entityType, String municipalityId, List<String> roles) {
        boolean isSuperAdmin = roles != null && roles.contains("SUPER_ADMIN");
        if (!isSuperAdmin && (municipalityId == null || municipalityId.isBlank())) {
            return Flux.error(new UnauthorizedException("Organización requerida"));
        }
        boolean isMunicipalStaff = municipalityId != null && roles != null
                && (roles.contains("MUNICIPALIDAD_ADMIN") || roles.contains("ANALISTA"));

        Flux<Alert> alerts;
        if (isSuperAdmin && (municipalityId == null || municipalityId.isBlank())) {
            alerts = alertRepositoryPort.findByPriority(priority);
        } else if (municipalityId != null && !municipalityId.isBlank()) {
            alerts = alertRepositoryPort.findByOrganizationIdAndPriority(municipalityId, priority);
        } else {
            return Flux.error(new UnauthorizedException("Organización requerida"));
        }
        if (!isSuperAdmin && !isMunicipalStaff) {
            List<String> allowed = entityType != null ? mapEntityTypeToEmergencyTypes(entityType) : List.of();
            alerts = alerts.filter(a -> allowed.contains(a.getEmergencyType()));
        }

        return alerts;
    }

    @Override
    public Flux<Alert> getAlertsByPriority(String priority, String entityType, List<String> roles) {
        return getAlertsByPriority(priority, entityType, null, roles);
    }

    @Override
    public Mono<Long> countAlertsByStatus(String status, String entityType, String municipalityId, List<String> roles) {
        boolean isSuperAdmin = roles != null && roles.contains("SUPER_ADMIN");
        if (!isSuperAdmin && (municipalityId == null || municipalityId.isBlank())) {
            return Mono.error(new UnauthorizedException("Organización requerida"));
        }
        if (municipalityId != null && !municipalityId.isBlank()) {
            if (entityType != null && !entityType.isBlank()) {
                List<String> allowed = mapEntityTypeToEmergencyTypes(entityType);
                return alertRepositoryPort.findByOrganizationIdAndStatus(municipalityId, status)
                        .filter(a -> allowed.contains(a.getEmergencyType()))
                        .count();
            }
            return alertRepositoryPort.countByOrganizationIdAndStatus(municipalityId, status);
        }
        if (isSuperAdmin || entityType == null) {
            return alertRepositoryPort.countByStatus(status);
        }
        List<String> allowed = mapEntityTypeToEmergencyTypes(entityType);
        return alertRepositoryPort.findByStatus(status)
                .filter(a -> allowed.contains(a.getEmergencyType()))
                .count();
    }

    @Override
    public Mono<Long> countAlertsByStatus(String status, String entityType, List<String> roles) {
        return countAlertsByStatus(status, entityType, null, roles);
    }

    private Flux<Alert> addIncidentIds(Flux<Alert> alerts, String token) {
        return alerts.flatMap(alert -> incidentClientPort.findIncidentsByAlertId(alert.getId(), token)
                .next()
                .map(incidentId -> {
                    alert.setIncidentId(incidentId);
                    return alert;
                })
                .defaultIfEmpty(alert)
                .onErrorResume(e -> {
                    log.warn("Could not retrieve incident for alert {}: {}", redact(alert.getId()), e.getClass().getSimpleName());
                    return Mono.just(alert);
                }));
    }

    @Override
    public Mono<Alert> cancelAlert(String alertId, String tokenUserId, String organizationId) {
        log.info("User {} attempting to cancel alert {}", redact(tokenUserId), redact(alertId));
        if (tokenUserId == null || tokenUserId.isBlank()) {
            return Mono.error(new AuthenticationException("Identidad requerida"));
        }
        // SEC-009-B: Mutations strictly require tenant context
        if (organizationId == null || organizationId.isBlank()) {
            return Mono.error(new UnauthorizedException("Organización requerida"));
        }

        return alertRepositoryPort.findByIdAndOrganizationId(alertId, organizationId)
                .switchIfEmpty(Mono.error(new ResourceNotFoundException("Alerta no encontrada")))
                .flatMap(alert -> {
                    // SEC-010 / SEC-017: Reject resources without revealing existence to non-owners
                    if (alert.getReporterUserId() == null || !alert.getReporterUserId().equals(tokenUserId)) {
                        return Mono.error(new ResourceNotFoundException("Alerta no encontrada"));
                    }
                    alert.cancel();
                    return alertRepositoryPort.save(alert);
                })
                .flatMap(savedAlert ->
                        recordAudit(tokenUserId, savedAlert.getOrganizationId(),
                                "ALERT_CANCELLED", savedAlert.getId(), "SUCCESS", "Alert cancelled by issuer")
                                .thenReturn(savedAlert)
                )
                .onErrorResume(error ->
                        recordAudit(tokenUserId, organizationId,
                                "ALERT_CANCELLED", alertId, "FAILED", "Alert cancellation failed: " + error.getClass().getSimpleName())
                                .then(Mono.error(error))
                );
    }

    @Override
    public Mono<Alert> addEvidence(String alertId, String tokenUserId, String organizationId, List<Evidence> newEvidences, String token) {
        log.info("User {} attempting to add evidence to alert {}", redact(tokenUserId), redact(alertId));
        // SEC-011: Require valid authentication credential before performing protected mutations and inter-service calls
        if (token == null || token.isBlank()) {
            return Mono.error(new AuthenticationException("Token de autenticación requerido"));
        }
        if (tokenUserId == null || tokenUserId.isBlank()) {
            return Mono.error(new AuthenticationException("Identidad requerida"));
        }
        // SEC-009-B: Mutations strictly require tenant context
        if (organizationId == null || organizationId.isBlank()) {
            return Mono.error(new UnauthorizedException("Organización requerida"));
        }

        return alertRepositoryPort.findByIdAndOrganizationId(alertId, organizationId)
                .switchIfEmpty(Mono.error(new ResourceNotFoundException("Alerta no encontrada")))
                .flatMap(alert -> {
                    // SEC-010 / SEC-017: Reject resources without revealing existence to non-owners
                    if (alert.getReporterUserId() == null || !alert.getReporterUserId().equals(tokenUserId)) {
                        return Mono.error(new ResourceNotFoundException("Alerta no encontrada"));
                    }
                    if (!alert.addEvidence(newEvidences)) {
                        log.info("Idempotent addEvidence: all evidence items already present for alert {}", redact(alert.getId()));
                        return Mono.just(alert);
                    }
                    alert.setUpdatedAt(Instant.now());
                    return alertRepositoryPort.save(alert);
                })
                .flatMap(savedAlert ->
                        incidentClientPort.registerLateEvidence(savedAlert.getId(), newEvidences, token)
                                .thenReturn(savedAlert)
                                .onErrorResume(e -> {
                                    if (e instanceof UnauthorizedException) {
                                        return Mono.error(e);
                                    }
                                    log.warn("Alert {} updated with evidence, but registerLateEvidence failed error={}",
                                            redact(savedAlert.getId()), e.getClass().getSimpleName());
                                    return Mono.just(savedAlert);
                                })
                )
                .flatMap(savedAlert ->
                        recordAudit(tokenUserId, savedAlert.getOrganizationId(),
                                "ALERT_EVIDENCE_ADDED", savedAlert.getId(), "SUCCESS", "Evidence added successfully")
                                .thenReturn(savedAlert)
                )
                .onErrorResume(error ->
                        recordAudit(tokenUserId, organizationId,
                                "ALERT_EVIDENCE_ADDED", alertId, "FAILED", "Add evidence failed: " + error.getClass().getSimpleName())
                                .then(Mono.error(error))
                )
                .doOnSuccess(a -> log.info("Evidence successfully added to alert {}", redact(alertId)))
                .doOnError(e -> log.error("Error adding evidence error={}", e.getClass().getSimpleName()));
    }

    private List<String> mapEntityTypeToEmergencyTypes(String entityType) {
        if (entityType == null) return Collections.emptyList();
        return switch (entityType.toUpperCase()) {
            case "POLICIA", "POLICIA_NACIONAL", "SERENAZGO" ->
                    List.of("ROBO", "VANDALISMO", "SOSPECHOSO", "PANICO", "SEGURIDAD", "VIOLENCIA", "VIOLENCIA_GENERO", "ACCIDENTE_TRANSITO", "OTRO");
            case "BOMBEROS" ->
                    List.of("INCENDIO", "ACCIDENTE_TRANSITO", "RESCATE", "DESASTRE_NATURAL", "EXPLOSION");
            case "HOSPITAL", "AMBULANCIA", "SAMU" ->
                    List.of("SALUD", "MEDICA", "EMERGENCIA_MEDICA", "ACCIDENTE_TRANSITO");
            case "DEFENSA_CIVIL" ->
                    List.of("DESASTRE_NATURAL", "INCENDIO");
            default -> Collections.emptyList();
        };
    }
}

