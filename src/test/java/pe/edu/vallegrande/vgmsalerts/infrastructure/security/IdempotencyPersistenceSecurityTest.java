package pe.edu.vallegrande.vgmsalerts.infrastructure.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsalerts.application.usecase.AlertService;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.model.Evidence;
import pe.edu.vallegrande.vgmsalerts.domain.model.Location;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.IncidentClientPort;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IdempotencyPersistenceSecurityTest {

    private TenantIsolationSecurityTest.InMemoryAlertRepository repository;
    private IncidentClientPort incidentClientPort;
    private pe.edu.vallegrande.vgmsalerts.domain.port.out.AuditLogRepositoryPort auditLogRepositoryPort;
    private AlertService alertService;

    @BeforeEach
    void setUp() {
        repository = new TenantIsolationSecurityTest.InMemoryAlertRepository();
        incidentClientPort = mock(IncidentClientPort.class);
        auditLogRepositoryPort = mock(pe.edu.vallegrande.vgmsalerts.domain.port.out.AuditLogRepositoryPort.class);
        when(auditLogRepositoryPort.record(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(incidentClientPort.processNewAlert(any(), any()))
                .thenReturn(Mono.just(new IncidentClientPort.LinkedIncident("inc-idemp-linked", "org-test", "150501")));
        when(incidentClientPort.registerLateEvidence(any(), any(), any()))
                .thenReturn(Mono.empty());
        alertService = new AlertService(repository, incidentClientPort, new pe.edu.vallegrande.vgmsalerts.application.mapper.AlertApplicationMapper(), auditLogRepositoryPort);
    }

    @Test
    @DisplayName("SEC-024-D: Repeated create alert with identical idempotency key persists exactly one record")
    void repeatedCreateAlertWithIdempotencyKeyPersistsSingleRecord() {
        Alert alertRequest = Alert.builder().build();
        alertRequest.setReporterUserId("citizen-user-01");
        alertRequest.setOrganizationId("org-test");
        alertRequest.setEmergencyType("INCENDIO");
        alertRequest.setLocation(new Location(-12.0464, -77.0428, "Av Test 123", "Ref Test"));
        alertRequest.setIdempotencyKey("IDEMP-KEY-OBSERVABLE-100");

        // Attempt 1: First creation
        StepVerifier.create(alertService.createAlert(alertRequest, "valid-token"))
                .expectNextMatches(created -> {
                    assertNotNull(created.getId());
                    assertEquals("IDEMP-KEY-OBSERVABLE-100", created.getIdempotencyKey());
                    return true;
                })
                .verifyComplete();

        // Observable assertion on persistence store: exactly 1 alert exists
        assertEquals(1, repository.findAll().collectList().block().size());
        Alert persistedFirst = repository.findByOrganizationIdAndIdempotencyKey("org-test", "IDEMP-KEY-OBSERVABLE-100").block();
        assertNotNull(persistedFirst);

        // Attempt 2: Identical retry request
        Alert retryRequest = Alert.builder().build();
        retryRequest.setReporterUserId("citizen-user-01");
        retryRequest.setOrganizationId("org-test");
        retryRequest.setEmergencyType("INCENDIO");
        retryRequest.setLocation(new Location(-12.0464, -77.0428, "Av Test 123", "Ref Test"));
        retryRequest.setIdempotencyKey("IDEMP-KEY-OBSERVABLE-100");

        StepVerifier.create(alertService.createAlert(retryRequest, "valid-token"))
                .expectNextMatches(result -> {
                    assertEquals(persistedFirst.getId(), result.getId());
                    assertEquals("IDEMP-KEY-OBSERVABLE-100", result.getIdempotencyKey());
                    return true;
                })
                .verifyComplete();

        // Observable assertion on persistence store: STILL exactly 1 alert exists! No duplicates created.
        assertEquals(1, repository.findAll().collectList().block().size());
    }

    @Test
    @DisplayName("SEC-022 / SEC-024-D: Repeated addEvidence deduplicates elements and prevents duplicate entries")
    void repeatedAddEvidenceDeduplicatesElements() {
        Alert alert = Alert.builder().build();
        alert.setReporterUserId("citizen-user-01");
        alert.setOrganizationId("org-test");
        alert.setEmergencyType("ROBO");
        alert.setLocation(new Location(-12.0464, -77.0428, "Av Test 123", "Ref Test"));
        alert.setIdempotencyKey("IDEMP-KEY-EVIDENCE-200");

        Alert createdAlert = alertService.createAlert(alert, "valid-token").block();
        assertNotNull(createdAlert);

        Evidence ev = new Evidence();
        ev.setType("FOTO");
        ev.setUrl("https://storage.example.org/photo-1.jpg");
        ev.setPublicId("pub-photo-1");

        // First addEvidence call
        StepVerifier.create(alertService.addEvidence(createdAlert.getId(), "citizen-user-01", "org-test", List.of(ev), "valid-token"))
                .expectNextMatches(res -> res.getEvidence() != null && res.getEvidence().size() == 1)
                .verifyComplete();

        // Repeated addEvidence call with the identical evidence item (retry)
        StepVerifier.create(alertService.addEvidence(createdAlert.getId(), "citizen-user-01", "org-test", List.of(ev), "valid-token"))
                .expectNextMatches(res -> res.getEvidence() != null && res.getEvidence().size() == 1)
                .verifyComplete();

        // Observable assertion on persistent store
        Alert stored = repository.findById(createdAlert.getId()).block();
        assertNotNull(stored);
        assertEquals(1, stored.getEvidence().size(), "Persistent store must not contain duplicate evidence entries");
    }
}
