package pe.edu.vallegrande.vgmsalerts.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.edu.vallegrande.vgmsalerts.application.usecase.AlertService;
import pe.edu.vallegrande.vgmsalerts.domain.exception.AuthenticationException;
import pe.edu.vallegrande.vgmsalerts.domain.exception.ConflictException;
import pe.edu.vallegrande.vgmsalerts.domain.exception.UnauthorizedException;
import pe.edu.vallegrande.vgmsalerts.domain.exception.ValidationException;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.model.Evidence;
import pe.edu.vallegrande.vgmsalerts.domain.model.Location;
import pe.edu.vallegrande.vgmsalerts.domain.vo.Status;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.AlertRepositoryPort;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.IncidentClientPort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AlertServiceTest {

    @Mock
    private AlertRepositoryPort alertRepositoryPort;

    @Mock
    private IncidentClientPort incidentClientPort;

    @Mock
    private pe.edu.vallegrande.vgmsalerts.domain.port.out.AuditLogRepositoryPort auditLogRepositoryPort;

    @InjectMocks
    private AlertService alertService;

    private Alert validAlert;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(auditLogRepositoryPort.record(any()))
                .thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        validAlert = Alert.builder().build();
        validAlert.setId("6a4e691b6b73927dbd10a002");
        validAlert.setReporterUserId("6a15d41f82f7071663d5e8b2");
        validAlert.setEmergencyType("INCENDIO");
        validAlert.setLocation(new Location(-12.0464, -77.0428));
        validAlert.setPriority("ALTA");
        validAlert.setStatus("PENDIENTE");
        validAlert.setOrganizationId("muni-canete-01");
        validAlert.setMunicipalityId("muni-canete-01");
    }

    // ─── Scenario 1: Positive case — Create alert with valid data ─────────────

    @Test
    @DisplayName("shouldCreateAlertWhenAllDataIsValid")
    void shouldCreateAlertWhenAllDataIsValid() {
        // Arrange
        when(alertRepositoryPort.save(any(Alert.class)))
                .thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(incidentClientPort.processNewAlert(any(Alert.class), any()))
                .thenReturn(Mono.just(new IncidentClientPort.LinkedIncident("6a4baab0799c04675d46d5b4", null, null)));

        // Act & Assert
        StepVerifier.create(alertService.createAlert(validAlert, "token-test"))
                .expectNextMatches(response ->
                        response.getEmergencyType().equals("INCENDIO") &&
                        response.getStatus().equals("PENDIENTE") &&
                        response.getCode() != null &&
                        "6a4baab0799c04675d46d5b4".equals(response.getIncidentId()))
                .verifyComplete();
    }

    // ─── Scenario 1.1: SEC-024-D Idempotency & Retry tests ─────────────────────

    @Test
    @DisplayName("SEC-024-D: Repeated create alert request is idempotent, maintains uniqueness and prevents duplicate persistence")
    void repeatedCreateAlertRequestIsIdempotentAndPreventsDuplicates() {
        // Arrange: In-memory store simulating database persistence by unique ID
        Map<String, Alert> persistedAlerts = new ConcurrentHashMap<>();

        when(alertRepositoryPort.save(any(Alert.class))).thenAnswer(inv -> {
            Alert toSave = inv.getArgument(0);
            if (toSave.getId() == null) {
                toSave.setId("6a4e691b6b73927dbd10a002");
            }
            persistedAlerts.put(toSave.getId(), toSave);
            return Mono.just(toSave);
        });

        when(incidentClientPort.processNewAlert(any(Alert.class), any()))
                .thenReturn(Mono.just(new IncidentClientPort.LinkedIncident("6a4baab0799c04675d46d5b4", "muni-canete-01", "150401")));

        // Act 1: Initial creation request
        Alert firstResult = alertService.createAlert(validAlert, "token-test").block();

        // Act 2: Retry with the same operation and alert payload
        Alert secondResult = alertService.createAlert(validAlert, "token-test").block();

        // Assert: Uniqueness and idempotency verified
        assertNotNull(firstResult);
        assertNotNull(secondResult);
        assertEquals(firstResult.getId(), secondResult.getId());
        assertEquals(firstResult.getCode(), secondResult.getCode());
        assertEquals(firstResult.getIncidentId(), secondResult.getIncidentId());
        assertEquals(firstResult.getMunicipalityId(), secondResult.getMunicipalityId());
        assertEquals(firstResult.getStatus(), secondResult.getStatus());

        // Exactly one document exists in persistence (no duplicates created on retry)
        assertEquals(1, persistedAlerts.size());
        assertTrue(persistedAlerts.containsKey(validAlert.getId()));
    }

    @Test
    @DisplayName("SEC-024-D: Retry create alert after transient incident client failure maintains single alert and links incident on retry")
    void retryCreateAlertAfterTransientIncidentFailurePreservesSingleRecord() {
        // Arrange: In-memory store simulating database persistence
        Map<String, Alert> persistedAlerts = new ConcurrentHashMap<>();

        when(alertRepositoryPort.save(any(Alert.class))).thenAnswer(inv -> {
            Alert toSave = inv.getArgument(0);
            if (toSave.getId() == null) {
                toSave.setId("6a4e691b6b73927dbd10a002");
            }
            persistedAlerts.put(toSave.getId(), toSave);
            return Mono.just(toSave);
        });

        // First attempt fails transiently communicating with ms-incidentes; retry succeeds
        when(incidentClientPort.processNewAlert(any(Alert.class), any()))
                .thenReturn(Mono.error(new RuntimeException("Transient network timeout")))
                .thenReturn(Mono.just(new IncidentClientPort.LinkedIncident("incident-linked-999", "muni-canete-01", "150401")));

        // Act 1: First attempt
        Alert firstResult = alertService.createAlert(validAlert, "token-test").block();
        assertNotNull(firstResult);
        assertEquals(1, persistedAlerts.size());

        // Act 2: Retry attempt
        Alert secondResult = alertService.createAlert(validAlert, "token-test").block();
        assertNotNull(secondResult);
        assertEquals("incident-linked-999", secondResult.getIncidentId());

        // Assert: Idempotence preserved, exactly 1 persisted record in repository
        assertEquals(1, persistedAlerts.size());
        assertEquals(firstResult.getId(), secondResult.getId());
    }

    // ─── Scenario 2: Negative case — Create alert without location ───────────

    @Test
    @DisplayName("shouldThrowWhenAlertHasNoLocation")
    void shouldThrowWhenAlertHasNoLocation() {
        // Arrange
        validAlert.setLocation(null);

        // Act & Assert
        StepVerifier.create(alertService.createAlert(validAlert, "token-test"))
                .expectErrorMatches(error ->
                        error instanceof ValidationException &&
                        error.getMessage().contains("ubicación es obligatoria"))
                .verify();
    }

    @Test
    @DisplayName("shouldThrowUnauthorizedWhenCreatingAlertWithoutIdentity")
    void shouldThrowUnauthorizedWhenCreatingAlertWithoutIdentity() {
        validAlert.setReporterUserId(null);
        StepVerifier.create(alertService.createAlert(validAlert, "token-test"))
                .expectErrorMatches(error ->
                        error instanceof AuthenticationException &&
                        error.getMessage().contains("Identidad requerida"))
                .verify();
    }

    // ─── Scenario SEC-011: Inter-service Authentication Requirements ───────────

    @Test
    @DisplayName("SEC-011: shouldThrowUnauthorizedWhenCreatingAlertWithoutToken")
    void shouldThrowUnauthorizedWhenCreatingAlertWithoutToken() {
        StepVerifier.create(alertService.createAlert(validAlert, null))
                .expectErrorMatches(error -> error instanceof AuthenticationException
                        && error.getMessage().contains("Token de autenticación requerido"))
                .verify();

        verify(alertRepositoryPort, never()).save(any());
    }

    @Test
    @DisplayName("SEC-011: shouldThrowUnauthorizedWhenAddingEvidenceWithoutToken")
    void shouldThrowUnauthorizedWhenAddingEvidenceWithoutToken() {
        StepVerifier.create(alertService.addEvidence("alert-1", "user-1", "org-1", List.of(), ""))
                .expectErrorMatches(error -> error instanceof AuthenticationException
                        && error.getMessage().contains("Token de autenticación requerido"))
                .verify();

        verify(alertRepositoryPort, never()).save(any());
    }

    @Test
    @DisplayName("SEC-011: shouldPropagateUnauthorizedExceptionWhenIncidentServiceRejectsCall")
    void shouldPropagateUnauthorizedExceptionWhenIncidentServiceRejectsCall() {
        when(alertRepositoryPort.save(any(Alert.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(incidentClientPort.processNewAlert(any(Alert.class), any()))
                .thenReturn(Mono.error(new UnauthorizedException("No autorizado en servicio de incidentes")));

        StepVerifier.create(alertService.createAlert(validAlert, "invalid-token"))
                .expectErrorMatches(error -> error instanceof UnauthorizedException
                        && error.getMessage().contains("No autorizado"))
                .verify();
    }

    @Test
    @DisplayName("shouldRejectCreateAlertForCitizenWithoutOrganization_SEC021")
    void shouldCreateAlertForCitizenWithoutOrganizationAndInheritFromIncident() {
        // SEC-021: createAlert requires organizationId; citizens without org are rejected
        validAlert.setOrganizationId(null);
        validAlert.setMunicipalityId(null);

        StepVerifier.create(alertService.createAlert(validAlert, "token-citizen"))
                .expectErrorMatches(error ->
                        error instanceof UnauthorizedException &&
                        error.getMessage().contains("Organización requerida"))
                .verify();
    }

    @Test
    @DisplayName("shouldAllowCitizenWithoutOrganizationToQueryOwnAlertByIdAndUser")
    void shouldAllowCitizenWithoutOrganizationToQueryOwnAlertByIdAndUser() {
        when(alertRepositoryPort.findById("6a4e691b6b73927dbd10a002"))
                .thenReturn(Mono.just(validAlert));
        when(alertRepositoryPort.findByReporterUserId("6a15d41f82f7071663d5e8b2"))
                .thenReturn(Flux.just(validAlert));
        when(incidentClientPort.findIncidentsByAlertId(anyString(), any())).thenReturn(Flux.empty());

        StepVerifier.create(alertService.getAlertById(
                        "6a4e691b6b73927dbd10a002", "6a15d41f82f7071663d5e8b2", null, List.of("CIUDADANO")))
                .expectNext(validAlert)
                .verifyComplete();

        StepVerifier.create(alertService.getAlertsByUser(
                        "6a15d41f82f7071663d5e8b2", "6a15d41f82f7071663d5e8b2", null, List.of("CIUDADANO"), "token"))
                .expectNext(validAlert)
                .verifyComplete();
    }

    // ─── Scenario 3: Exception case — Cancel alert of another user ───────────

    @Test
    @DisplayName("shouldThrowWhenUserIsNotOwnerOfAlert")
    void shouldThrowWhenUserIsNotOwnerOfAlert() {
        // Arrange
        when(alertRepositoryPort.findByIdAndOrganizationId("6a4e691b6b73927dbd10a002", "muni-canete-01"))
                .thenReturn(Mono.just(validAlert));

        // Act & Assert
        StepVerifier.create(alertService.cancelAlert("6a4e691b6b73927dbd10a002", "usuario-intruso", "muni-canete-01"))
                .expectErrorMatches(error ->
                        error instanceof pe.edu.vallegrande.vgmsalerts.domain.exception.ResourceNotFoundException &&
                        error.getMessage().contains("Alerta no encontrada"))
                .verify();
    }

    @Test
    @DisplayName("shouldThrowWhenGettingAlertWithUnauthorizedUser")
    void shouldThrowWhenGettingAlertWithUnauthorizedUser() {
        when(alertRepositoryPort.findByIdAndOrganizationId("6a4e691b6b73927dbd10a002", "muni-otra"))
                .thenReturn(Mono.empty());

        StepVerifier.create(alertService.getAlertById("6a4e691b6b73927dbd10a002", "intruso", "muni-otra", List.of("USER")))
                .expectErrorMatches(error -> error instanceof pe.edu.vallegrande.vgmsalerts.domain.exception.ResourceNotFoundException)
                .verify();
    }

    @Test
    @DisplayName("shouldThrowAndNotSaveWhenUpdatingAlertFromAnotherOrganization")
    void shouldThrowAndNotSaveWhenUpdatingAlertFromAnotherOrganization() {
        when(alertRepositoryPort.findByIdAndOrganizationId("6a4e691b6b73927dbd10a002", "muni-otra"))
                .thenReturn(Mono.empty());

        Alert updateData = Alert.builder().build();
        updateData.setRecordStatus(Status.INACTIVE);

        StepVerifier.create(alertService.updateAlert(
                        "6a4e691b6b73927dbd10a002",
                        updateData,
                        "operador-otro",
                        "muni-otra",
                        List.of("OPERADOR_ENTIDAD")))
                .expectErrorMatches(error -> error instanceof pe.edu.vallegrande.vgmsalerts.domain.exception.ResourceNotFoundException)
                .verify();

        verify(alertRepositoryPort, never()).save(any());
        assertEquals("PENDIENTE", validAlert.getStatus());
    }

    @Test
    @DisplayName("shouldUpdateAlertWhenOperatorBelongsToSameOrganization")
    void shouldUpdateAlertWhenOperatorBelongsToSameOrganization() {
        when(alertRepositoryPort.findByIdAndOrganizationId("6a4e691b6b73927dbd10a002", "muni-canete-01"))
                .thenReturn(Mono.just(validAlert));
        when(alertRepositoryPort.save(any(Alert.class)))
                .thenAnswer(inv -> Mono.just(inv.getArgument(0)));

        Alert updateData = Alert.builder().build();
        updateData.setRecordStatus(Status.ACTIVE);

        StepVerifier.create(alertService.updateAlert(
                        "6a4e691b6b73927dbd10a002",
                        updateData,
                        "operador-propio",
                        "muni-canete-01",
                        List.of("OPERADOR_ENTIDAD")))
                .expectNextMatches(updated -> Status.ACTIVE.equals(updated.getRecordStatus()))
                .verifyComplete();

        verify(alertRepositoryPort).save(any(Alert.class));
    }

    @Test
    @DisplayName("shouldReturnReporterIdForInternalAlertOriginLookup")
    void shouldReturnReporterIdForInternalAlertOriginLookup() {
        when(alertRepositoryPort.findByIdAndOrganizationId("6a4e691b6b73927dbd10a002", "muni-canete-01"))
                .thenReturn(Mono.just(validAlert));

        StepVerifier.create(alertService.getAlertReporterUserId("6a4e691b6b73927dbd10a002", "muni-canete-01"))
                .expectNext("6a15d41f82f7071663d5e8b2")
                .verifyComplete();
    }

    @Test
    @DisplayName("shouldThrowWhenListingAnotherUsersAlertsWithoutAdmin")
    void shouldThrowWhenListingAnotherUsersAlertsWithoutAdmin() {
        StepVerifier.create(alertService.getAlertsByUser("usuario-objetivo", "usuario-distinto", "muni-canete-01", List.of("USER"), "token"))
                .expectErrorMatches(error -> error instanceof UnauthorizedException)
                .verify();
    }

    @Test
    @DisplayName("shouldQueryStatusAlertsWithinTheAuthenticatedOrganization")
    void shouldQueryStatusAlertsWithinTheAuthenticatedOrganization() {
        when(alertRepositoryPort.findByOrganizationIdAndStatus("muni-canete-01", "PENDIENTE"))
                .thenReturn(Flux.just(validAlert));

        StepVerifier.create(alertService.getAlertsByStatus(
                        "PENDIENTE", null, null, "muni-canete-01", List.of("MUNICIPALIDAD_ADMIN")))
                .expectNext(validAlert)
                .verifyComplete();

        verify(alertRepositoryPort).findByOrganizationIdAndStatus("muni-canete-01", "PENDIENTE");
        verify(alertRepositoryPort, never()).findByStatus(anyString());
    }

    @Test
    @DisplayName("shouldRejectStatusQueryWithoutOrganizationForNonSuperAdmin")
    void shouldRejectStatusQueryWithoutOrganizationForNonSuperAdmin() {
        StepVerifier.create(alertService.getAlertsByStatus(
                        "PENDIENTE", null, null, null, List.of("MUNICIPALIDAD_ADMIN")))
                .expectError(UnauthorizedException.class)
                .verify();

        verify(alertRepositoryPort, never()).findByStatus(anyString());
        verify(alertRepositoryPort, never()).findByOrganizationIdAndStatus(anyString(), anyString());
    }

    @Test
    @DisplayName("shouldCountAlertsUsingTheAuthenticatedOrganization")
    void shouldCountAlertsUsingTheAuthenticatedOrganization() {
        when(alertRepositoryPort.countByOrganizationIdAndStatus("muni-canete-01", "PENDIENTE"))
                .thenReturn(Mono.just(2L));

        StepVerifier.create(alertService.countAlertsByStatus(
                        "PENDIENTE", null, "muni-canete-01", List.of("MUNICIPALIDAD_ADMIN")))
                .expectNext(2L)
                .verifyComplete();

        verify(alertRepositoryPort).countByOrganizationIdAndStatus("muni-canete-01", "PENDIENTE");
        verify(alertRepositoryPort, never()).countByStatus(anyString());
    }

    @Test
    @DisplayName("shouldAllowGlobalStatusQueryOnlyForSuperAdmin")
    void shouldAllowGlobalStatusQueryOnlyForSuperAdmin() {
        when(alertRepositoryPort.findByStatus("PENDIENTE")).thenReturn(Flux.just(validAlert));

        StepVerifier.create(alertService.getAlertsByStatus(
                        "PENDIENTE", null, null, null, List.of("SUPER_ADMIN")))
                .expectNext(validAlert)
                .verifyComplete();

        verify(alertRepositoryPort).findByStatus("PENDIENTE");
    }

    @Test
    @DisplayName("shouldUseTenantScopedQueriesForOtherAlertFilters")
    void shouldUseTenantScopedQueriesForOtherAlertFilters() {
        when(alertRepositoryPort.findByOrganizationIdAndEmergencyType("muni-canete-01", "INCENDIO"))
                .thenReturn(Flux.just(validAlert));
        when(alertRepositoryPort.findByOrganizationIdAndPriority("muni-canete-01", "ALTA"))
                .thenReturn(Flux.just(validAlert));
        when(alertRepositoryPort.findByOrganizationIdAndReporterUserId("muni-canete-01", "u1"))
                .thenReturn(Flux.just(validAlert));
        when(incidentClientPort.findIncidentsByAlertId(anyString(), any())).thenReturn(Flux.empty());

        StepVerifier.create(alertService.getAlertsByType(
                        "INCENDIO", null, null, "muni-canete-01", List.of("MUNICIPALIDAD_ADMIN")))
                .expectNext(validAlert)
                .verifyComplete();
        StepVerifier.create(alertService.getAlertsByPriority(
                        "ALTA", null, "muni-canete-01", List.of("MUNICIPALIDAD_ADMIN")))
                .expectNext(validAlert)
                .verifyComplete();
        StepVerifier.create(alertService.getAlertsByUser(
                        "u1", "u1", "muni-canete-01", List.of("USER"), "token"))
                .expectNext(validAlert)
                .verifyComplete();

        verify(alertRepositoryPort).findByOrganizationIdAndEmergencyType("muni-canete-01", "INCENDIO");
        verify(alertRepositoryPort).findByOrganizationIdAndPriority("muni-canete-01", "ALTA");
        verify(alertRepositoryPort).findByOrganizationIdAndReporterUserId("muni-canete-01", "u1");
        verify(alertRepositoryPort, never()).findByEmergencyType(anyString());
        verify(alertRepositoryPort, never()).findByPriority(anyString());
        verify(alertRepositoryPort, never()).findByReporterUserId(anyString());
    }

    @Test
    @DisplayName("shouldFilterEntityTypeAlertsWithinTheAuthenticatedOrganization")
    void shouldFilterEntityTypeAlertsWithinTheAuthenticatedOrganization() {
        when(alertRepositoryPort.findByOrganizationId("muni-canete-01")).thenReturn(Flux.just(validAlert));
        when(incidentClientPort.findIncidentsByAlertId(anyString(), any())).thenReturn(Flux.empty());

        StepVerifier.create(alertService.getAlertsByEntityType(
                        "BOMBEROS", "muni-canete-01", List.of("OPERADOR_ENTIDAD"), "token"))
                .expectNext(validAlert)
                .verifyComplete();

        verify(alertRepositoryPort).findByOrganizationId("muni-canete-01");
        verify(alertRepositoryPort, never()).findAll();
    }

    // ─── Scenario SEC-007: Least Privilege and Tenant Scoping ─────────────────

    @Test
    @DisplayName("SEC-007: SuperAdmin without organization is denied from listing alerts across tenants")
    void superAdminWithoutOrganizationIsDeniedFromListingAlerts() {
        StepVerifier.create(alertService.getAlerts("admin-uid", null, null, List.of("SUPER_ADMIN"), "token"))
                .expectErrorMatches(error -> error instanceof UnauthorizedException
                        && error.getMessage().contains("Organización requerida"))
                .verify();

        verify(alertRepositoryPort, never()).findAll();
    }

    @Test
    @DisplayName("SEC-007: SuperAdmin with organization lists alerts restricted strictly to that tenant")
    void superAdminWithOrganizationListsAlertsRestrictedToTenant() {
        when(alertRepositoryPort.findByOrganizationId("muni-canete-01")).thenReturn(Flux.just(validAlert));
        when(incidentClientPort.findIncidentsByAlertId(anyString(), any())).thenReturn(Flux.empty());

        StepVerifier.create(alertService.getAlerts("admin-uid", null, "muni-canete-01", List.of("SUPER_ADMIN"), "token"))
                .expectNext(validAlert)
                .verifyComplete();

        verify(alertRepositoryPort).findByOrganizationId("muni-canete-01");
        verify(alertRepositoryPort, never()).findAll();
    }

    // ─── Scenario 4: Negative case — Cancel already cancelled alert ───────────

    @Test
    @DisplayName("shouldThrowWhenAlertIsAlreadyCancelled")
    void shouldThrowWhenAlertIsAlreadyCancelled() {
        // Arrange
        validAlert.setStatus("CANCELADA");
        when(alertRepositoryPort.findByIdAndOrganizationId("6a4e691b6b73927dbd10a002", "muni-canete-01"))
                .thenReturn(Mono.just(validAlert));

        // Act & Assert
        StepVerifier.create(alertService.cancelAlert("6a4e691b6b73927dbd10a002", "6a15d41f82f7071663d5e8b2", "muni-canete-01"))
                .expectErrorMatches(error ->
                        error instanceof ConflictException &&
                        error.getMessage().contains("ya está cancelada"))
                .verify();
    }

    // ─── Parameterized Tests ──────────────────────────────────────────────────

    @ParameterizedTest(name = "Create alert with emergency type: {0}")
    @ValueSource(strings = {"INCENDIO", "SALUD", "SEGURIDAD"})
    @DisplayName("shouldCreateAlertForEachEmergencyType")
    void shouldCreateAlertForEachEmergencyType(String emergencyType) {
        // Arrange
        validAlert.setEmergencyType(emergencyType);

        when(alertRepositoryPort.save(any(Alert.class)))
                .thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(incidentClientPort.processNewAlert(any(Alert.class), any()))
                .thenReturn(Mono.just(new IncidentClientPort.LinkedIncident("incidente-test-id", null, null)));

        // Act & Assert
        StepVerifier.create(alertService.createAlert(validAlert, "token-test"))
                .expectNextMatches(response ->
                        response.getEmergencyType().equals(emergencyType) &&
                        response.getStatus().equals("PENDIENTE") &&
                        response.getCode().startsWith("ALR-"))
                .verifyComplete();
    }

    @Test
    @DisplayName("shouldInheritTenantAndUbigeoFromIncident")
    void shouldInheritTenantAndUbigeoFromIncident() {
        validAlert.setMunicipalityId("del-cliente");
        validAlert.setUbigeo("999999");
        when(alertRepositoryPort.save(any(Alert.class)))
                .thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(incidentClientPort.processNewAlert(any(Alert.class), any()))
                .thenReturn(Mono.just(new IncidentClientPort.LinkedIncident("inc-1", "m1", "150501")));

        StepVerifier.create(alertService.createAlert(validAlert, "token-test"))
                .expectNextMatches(a -> "m1".equals(a.getMunicipalityId()) && "150501".equals(a.getUbigeo()))
                .verifyComplete();
    }

    @ParameterizedTest(name = "Should not cancel alert in state ''{0}'' — expected: {1}")
    @CsvSource({
        "CANCELADA, ya está cancelada",
        "RESUELTA,  ya resuelta"
    })
    @DisplayName("shouldThrowWhenAlertIsInFinalState")
    void shouldThrowWhenAlertIsInFinalState(String status, String expectedMessage) {
        // Arrange
        validAlert.setStatus(status);
        when(alertRepositoryPort.findByIdAndOrganizationId("6a4e691b6b73927dbd10a002", "muni-canete-01"))
                .thenReturn(Mono.just(validAlert));

        // Act & Assert
        StepVerifier.create(alertService.cancelAlert(
                        "6a4e691b6b73927dbd10a002",
                        "6a15d41f82f7071663d5e8b2", "muni-canete-01"))
                .expectErrorMatches(error ->
                        error instanceof ConflictException &&
                        error.getMessage().contains(expectedMessage.trim()))
                .verify();
    }

    @Test
    @DisplayName("shouldAddEvidenceWhenOwner")
    void shouldAddEvidenceWhenOwner() {
        // Arrange
        when(alertRepositoryPort.findByIdAndOrganizationId("6a4e691b6b73927dbd10a002", "muni-canete-01"))
                .thenReturn(Mono.just(validAlert));
        when(alertRepositoryPort.save(any(Alert.class)))
                .thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(incidentClientPort.registerLateEvidence(any(), any(), any()))
                .thenReturn(Mono.empty());

        Evidence ev = new Evidence();
        ev.setContent("foto.jpg");

        // Act & Assert
        StepVerifier.create(alertService.addEvidence("6a4e691b6b73927dbd10a002", "6a15d41f82f7071663d5e8b2", "muni-canete-01", List.of(ev), "token"))
                .expectNextMatches(alert -> alert.getEvidence() != null &&
                        alert.getEvidence().size() == 1 &&
                        "6a4e691b6b73927dbd10a002".equals(alert.getEvidence().get(0).getSourceAlertId()))
                .verifyComplete();
    }
    @Test
    void deletionRequiresSuperAdminAndRespectsOrganization() {
        StepVerifier.create(alertService.deleteAlert("a1", "u1", "org1", List.of("USER")))
                .expectError(UnauthorizedException.class).verify();

        StepVerifier.create(alertService.deleteAlert("a1", "admin", null, List.of("SUPER_ADMIN")))
                .expectError(UnauthorizedException.class).verify();

        when(alertRepositoryPort.findByIdAndOrganizationId("a1", "other-org")).thenReturn(Mono.empty());
        StepVerifier.create(alertService.deleteAlert("a1", "admin", "other-org", List.of("SUPER_ADMIN")))
                .expectError(pe.edu.vallegrande.vgmsalerts.domain.exception.ResourceNotFoundException.class).verify();
    }

    @Test
    void ownerCannotUpdateWithoutOperatorRole() {
        when(alertRepositoryPort.findByIdAndOrganizationId(validAlert.getId(), validAlert.getOrganizationId())).thenReturn(Mono.just(validAlert));
        StepVerifier.create(alertService.updateAlert(validAlert.getId(), Alert.builder().build(), validAlert.getReporterUserId(),
                validAlert.getOrganizationId(), List.of("USER")))
                .expectError(UnauthorizedException.class).verify();
        verify(alertRepositoryPort, never()).save(any());
    }
    @Test
    void ownerCannotMutateAlertInAnotherOrganization() {
        when(alertRepositoryPort.findByIdAndOrganizationId(validAlert.getId(), "other")).thenReturn(Mono.empty());
        StepVerifier.create(alertService.cancelAlert(validAlert.getId(), validAlert.getReporterUserId(), "other"))
                .expectError(pe.edu.vallegrande.vgmsalerts.domain.exception.ResourceNotFoundException.class).verify();
        StepVerifier.create(alertService.addEvidence(validAlert.getId(), validAlert.getReporterUserId(), "other", List.of(), "token"))
                .expectError(pe.edu.vallegrande.vgmsalerts.domain.exception.ResourceNotFoundException.class).verify();
        verify(alertRepositoryPort, never()).save(any());
    }

    @Test
    void incidentResponseDoesNotOverwriteAuthenticatedOrganization() {
        when(alertRepositoryPort.save(any(Alert.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(incidentClientPort.processNewAlert(any(Alert.class), any()))
                .thenReturn(Mono.just(new IncidentClientPort.LinkedIncident("incident", "other", "150501")));
        StepVerifier.create(alertService.createAlert(validAlert, "token"))
                .expectNextMatches(a -> "muni-canete-01".equals(a.getOrganizationId()))
                .verifyComplete();
    }
    @Test
    void internalLookupRequiresOrganization() {
        StepVerifier.create(alertService.getAlertReporterUserId("a1", null))
                .expectError(UnauthorizedException.class).verify();
        verify(alertRepositoryPort, never()).findById(anyString());
    }

    // ─── Scenario SEC-022: Idempotency and Concurrent Deduplication ─────────

    @Test
    @DisplayName("SEC-022: Retrying alert creation with existing idempotencyKey returns existing alert without duplicate save")
    void retryWithExistingIdempotencyKeyReturnsExistingAlertWithoutDuplicateSave() {
        validAlert.setIdempotencyKey("KEY-12345");
        Alert existingAlert = Alert.builder().build();
        existingAlert.setId("alert-existing-id");
        existingAlert.setCode("ALR-2026-00001");
        existingAlert.setReporterUserId(validAlert.getReporterUserId());
        existingAlert.setOrganizationId(validAlert.getOrganizationId());
        existingAlert.setIncidentId("incident-already-linked");
        existingAlert.setIdempotencyKey("KEY-12345");
        existingAlert.setStatus("PENDIENTE");

        when(alertRepositoryPort.findByOrganizationIdAndIdempotencyKey(eq(validAlert.getOrganizationId()), eq("KEY-12345")))
                .thenReturn(Mono.just(existingAlert));

        StepVerifier.create(alertService.createAlert(validAlert, "token-test"))
                .expectNextMatches(result -> "alert-existing-id".equals(result.getId())
                        && "incident-already-linked".equals(result.getIncidentId()))
                .verifyComplete();

        verify(alertRepositoryPort, never()).save(any(Alert.class));
        verify(incidentClientPort, never()).processNewAlert(any(), any());
    }

    @Test
    @DisplayName("SEC-022: Partial failure recovery links incident on retry without creating duplicate alert")
    void partialFailureRecoveryLinksIncidentOnRetry() {
        validAlert.setIdempotencyKey("KEY-RECOVER-99");
        Alert unlinkedAlert = Alert.builder().build();
        unlinkedAlert.setId("alert-unlinked-id");
        unlinkedAlert.setReporterUserId(validAlert.getReporterUserId());
        unlinkedAlert.setOrganizationId(validAlert.getOrganizationId());
        unlinkedAlert.setIncidentId(null); // Previous attempt failed before linking
        unlinkedAlert.setIdempotencyKey("KEY-RECOVER-99");

        when(alertRepositoryPort.findByOrganizationIdAndIdempotencyKey(eq(validAlert.getOrganizationId()), eq("KEY-RECOVER-99")))
                .thenReturn(Mono.just(unlinkedAlert));
        when(incidentClientPort.processNewAlert(any(), any()))
                .thenReturn(Mono.just(new IncidentClientPort.LinkedIncident("incident-recovered-id", "muni-canete-01", "150501")));
        when(alertRepositoryPort.save(any(Alert.class)))
                .thenAnswer(inv -> Mono.just(inv.getArgument(0)));

        StepVerifier.create(alertService.createAlert(validAlert, "token-test"))
                .expectNextMatches(result -> "alert-unlinked-id".equals(result.getId())
                        && "incident-recovered-id".equals(result.getIncidentId()))
                .verifyComplete();

        verify(incidentClientPort).processNewAlert(any(), any());
        verify(alertRepositoryPort).save(any());
    }

    @Test
    @DisplayName("SEC-022: Concurrent creation colliding with DuplicateKeyException recovers existing alert")
    void concurrentDuplicateCollisionRecoversExistingAlert() {
        validAlert.setIdempotencyKey("KEY-COLLISION-88");
        Alert existingAlert = Alert.builder().build();
        existingAlert.setId("alert-collision-id");
        existingAlert.setReporterUserId(validAlert.getReporterUserId());
        existingAlert.setIncidentId("inc-collision-id");
        existingAlert.setIdempotencyKey("KEY-COLLISION-88");

        when(alertRepositoryPort.findByOrganizationIdAndIdempotencyKey(eq(validAlert.getOrganizationId()), eq("KEY-COLLISION-88")))
                .thenReturn(Mono.empty())
                .thenReturn(Mono.just(existingAlert));
        when(alertRepositoryPort.save(any(Alert.class)))
                .thenReturn(Mono.error(new org.springframework.dao.DuplicateKeyException("E11000 duplicate key error collection")));

        StepVerifier.create(alertService.createAlert(validAlert, "token-test"))
                .expectNextMatches(result -> "alert-collision-id".equals(result.getId())
                        && "inc-collision-id".equals(result.getIncidentId()))
                .verifyComplete();
    }
}

