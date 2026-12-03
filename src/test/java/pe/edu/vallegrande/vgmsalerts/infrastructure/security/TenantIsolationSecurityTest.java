package pe.edu.vallegrande.vgmsalerts.infrastructure.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsalerts.application.usecase.AlertService;
import pe.edu.vallegrande.vgmsalerts.domain.exception.ResourceNotFoundException;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.model.Location;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.AlertRepositoryPort;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.IncidentClientPort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TenantIsolationSecurityTest {

    private InMemoryAlertRepository repository;
    private IncidentClientPort incidentClientPort;
    private pe.edu.vallegrande.vgmsalerts.domain.port.out.AuditLogRepositoryPort auditLogRepositoryPort;
    private AlertService alertService;

    private Alert alertAlpha;
    private Alert alertBeta;

    @BeforeEach
    void setUp() {
        repository = new InMemoryAlertRepository();
        incidentClientPort = mock(IncidentClientPort.class);
        auditLogRepositoryPort = mock(pe.edu.vallegrande.vgmsalerts.domain.port.out.AuditLogRepositoryPort.class);
        when(auditLogRepositoryPort.record(org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        alertService = new AlertService(repository, incidentClientPort, new pe.edu.vallegrande.vgmsalerts.application.mapper.AlertApplicationMapper(), auditLogRepositoryPort);

        // Tenant Alpha alert fixture
        alertAlpha = Alert.builder().build();
        alertAlpha.setId("alert-org-alpha-01");
        alertAlpha.setReporterUserId("citizen-alpha");
        alertAlpha.setOrganizationId("org-alpha");
        alertAlpha.setMunicipalityId("org-alpha");
        alertAlpha.setStatus("PENDIENTE");
        alertAlpha.setPriority("MEDIA");
        alertAlpha.setEmergencyType("INCENDIO");
        alertAlpha.setLocation(new Location(-12.0464, -77.0428, "Av Alpha 123", "Ref A"));
        alertAlpha.setCreatedAt(Instant.now());
        repository.saveSync(alertAlpha);

        // Tenant Beta alert fixture
        alertBeta = Alert.builder().build();
        alertBeta.setId("alert-org-beta-01");
        alertBeta.setReporterUserId("citizen-beta");
        alertBeta.setOrganizationId("org-beta");
        alertBeta.setMunicipalityId("org-beta");
        alertBeta.setStatus("PENDIENTE");
        alertBeta.setPriority("ALTA");
        alertBeta.setEmergencyType("ROBO");
        alertBeta.setLocation(new Location(-12.0500, -77.0500, "Av Beta 456", "Ref B"));
        alertBeta.setCreatedAt(Instant.now());
        repository.saveSync(alertBeta);
    }

    @Test
    @DisplayName("SEC-024-A: Operator from org-beta cannot read alert belonging to org-alpha")
    void operatorFromOrgBetaCannotReadAlertFromOrgAlpha() {
        StepVerifier.create(alertService.getAlertById(
                        "alert-org-alpha-01",
                        "operator-beta",
                        "org-beta",
                        List.of("OPERADOR_ENTIDAD")))
                .expectError(ResourceNotFoundException.class)
                .verify();

        // Verify data remains intact in org-alpha
        Alert intact = repository.findByIdSync("alert-org-alpha-01");
        assertEquals("PENDIENTE", intact.getStatus());
        assertEquals("org-alpha", intact.getOrganizationId());
    }

    @Test
    @DisplayName("SEC-024-A: Operator from org-beta cannot modify alert belonging to org-alpha and data remains intact")
    void operatorFromOrgBetaCannotModifyAlertFromOrgAlpha() {
        Alert updatePayload = Alert.builder().build();
        updatePayload.setStatus("RESUELTA");
        updatePayload.setPriority("CRITICA");

        StepVerifier.create(alertService.updateAlert(
                        "alert-org-alpha-01",
                        updatePayload,
                        "operator-beta",
                        "org-beta",
                        List.of("OPERADOR_ENTIDAD")))
                .expectError(ResourceNotFoundException.class)
                .verify();

        // Verify data in org-alpha was NOT modified
        Alert intact = repository.findByIdSync("alert-org-alpha-01");
        assertEquals("PENDIENTE", intact.getStatus());
        assertEquals("MEDIA", intact.getPriority());
        assertEquals("org-alpha", intact.getOrganizationId());
    }

    @Test
    @DisplayName("SEC-024-A: Deletion scoped to org-beta cannot delete alert from org-alpha")
    void deletionScopedToOrgBetaCannotDeleteAlertFromOrgAlpha() {
        StepVerifier.create(alertService.deleteAlert(
                        "alert-org-alpha-01",
                        "admin-beta",
                        "org-beta",
                        List.of("SUPER_ADMIN")))
                .expectError(ResourceNotFoundException.class)
                .verify();

        // Verify alert still exists in org-alpha
        Alert intact = repository.findByIdSync("alert-org-alpha-01");
        assertEquals("alert-org-alpha-01", intact.getId());
        assertEquals("org-alpha", intact.getOrganizationId());
    }

    // Helper in-memory repository to test real observable persistence
    static class InMemoryAlertRepository implements AlertRepositoryPort {
        private final ConcurrentHashMap<String, Alert> db = new ConcurrentHashMap<>();

        public void saveSync(Alert alert) {
            db.put(alert.getId(), copy(alert));
        }

        public Alert findByIdSync(String id) {
            return copy(db.get(id));
        }

        private Alert copy(Alert a) {
            if (a == null) return null;
            Alert c = Alert.builder().build();
            c.setId(a.getId());
            c.setReporterUserId(a.getReporterUserId());
            c.setOrganizationId(a.getOrganizationId());
            c.setMunicipalityId(a.getMunicipalityId());
            c.setUbigeo(a.getUbigeo());
            c.setCode(a.getCode());
            c.setEmergencyType(a.getEmergencyType());
            c.setLocation(a.getLocation());
            c.setEvidence(a.getEvidence());
            c.setStatus(a.getStatus());
            c.setPriority(a.getPriority());
            c.setCreatedAt(a.getCreatedAt());
            c.setUpdatedAt(a.getUpdatedAt());
            c.setIncidentId(a.getIncidentId());
            c.setIdempotencyKey(a.getIdempotencyKey());
            c.setRecordStatus(a.getRecordStatus());
            return c;
        }

        @Override
        public Mono<Alert> save(Alert alert) {
            if (alert.getId() == null) {
                alert.setId("gen-" + System.nanoTime());
            }
            db.put(alert.getId(), copy(alert));
            return Mono.just(copy(alert));
        }

        @Override
        public Mono<Alert> findById(String id) {
            Alert a = db.get(id);
            return a != null ? Mono.just(copy(a)) : Mono.empty();
        }

        @Override
        public Mono<Alert> findByIdAndOrganizationId(String id, String organizationId) {
            Alert a = db.get(id);
            if (a != null && organizationId != null && organizationId.equals(a.getOrganizationId())) {
                return Mono.just(copy(a));
            }
            return Mono.empty();
        }

        @Override
        public Flux<Alert> findAll() {
            return Flux.fromIterable(db.values()).map(this::copy);
        }


        @Override
        public Mono<Void> deleteByIdAndOrganizationId(String id, String organizationId) {
            Alert a = db.get(id);
            if (a != null && organizationId != null && organizationId.equals(a.getOrganizationId())) {
                db.remove(id);
            }
            return Mono.empty();
        }

        @Override
        public Flux<Alert> findByReporterUserId(String reporterUserId) {
            return Flux.fromStream(db.values().stream().filter(a -> reporterUserId.equals(a.getReporterUserId())).map(this::copy));
        }

        @Override
        public Flux<Alert> findByOrganizationIdAndReporterUserId(String organizationId, String reporterUserId) {
            return Flux.fromStream(db.values().stream()
                    .filter(a -> organizationId.equals(a.getOrganizationId()) && reporterUserId.equals(a.getReporterUserId()))
                    .map(this::copy));
        }

        @Override
        public Flux<Alert> findByEmergencyType(String emergencyType) {
            return Flux.fromStream(db.values().stream().filter(a -> emergencyType.equals(a.getEmergencyType())).map(this::copy));
        }

        @Override
        public Flux<Alert> findByOrganizationIdAndEmergencyType(String organizationId, String emergencyType) {
            return Flux.fromStream(db.values().stream()
                    .filter(a -> organizationId.equals(a.getOrganizationId()) && emergencyType.equals(a.getEmergencyType()))
                    .map(this::copy));
        }

        @Override
        public Flux<Alert> findByStatus(String status) {
            return Flux.fromStream(db.values().stream().filter(a -> status.equals(a.getStatus())).map(this::copy));
        }

        @Override
        public Flux<Alert> findByOrganizationIdAndStatus(String organizationId, String status) {
            return Flux.fromStream(db.values().stream()
                    .filter(a -> organizationId.equals(a.getOrganizationId()) && status.equals(a.getStatus()))
                    .map(this::copy));
        }

        @Override
        public Flux<Alert> findByPriority(String priority) {
            return Flux.fromStream(db.values().stream().filter(a -> priority.equals(a.getPriority())).map(this::copy));
        }

        @Override
        public Flux<Alert> findByOrganizationIdAndPriority(String organizationId, String priority) {
            return Flux.fromStream(db.values().stream()
                    .filter(a -> organizationId.equals(a.getOrganizationId()) && priority.equals(a.getPriority()))
                    .map(this::copy));
        }

        @Override
        public Mono<Long> countByStatus(String status) {
            return Mono.just(db.values().stream().filter(a -> status.equals(a.getStatus())).count());
        }

        @Override
        public Mono<Long> countByOrganizationIdAndStatus(String organizationId, String status) {
            return Mono.just(db.values().stream()
                    .filter(a -> organizationId.equals(a.getOrganizationId()) && status.equals(a.getStatus())).count());
        }

        @Override
        public Flux<Alert> findByOrganizationId(String organizationId) {
            return Flux.fromStream(db.values().stream().filter(a -> organizationId.equals(a.getOrganizationId())).map(this::copy));
        }

        @Override
        public Mono<Alert> findByOrganizationIdAndIdempotencyKey(String organizationId, String idempotencyKey) {
            return Mono.justOrEmpty(db.values().stream()
                    .filter(a -> organizationId != null && organizationId.equals(a.getOrganizationId())
                            && idempotencyKey != null && idempotencyKey.equals(a.getIdempotencyKey()))
                    .findFirst().map(this::copy));
        }
    }
}
