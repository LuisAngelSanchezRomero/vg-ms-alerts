package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.Jwt;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.port.in.AlertUseCase;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.controller.AlertInternalRest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.controller.AlertRest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.AddEvidenceRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.CreateAlertRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.EvidenceRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.UpdateAlertRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.mapper.AlertDtoMapper;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AlertRestContractTest {
    private AlertUseCase useCase;
    private AlertRest controller;
    private Alert alert;
    private Jwt jwt;
    private List<String> roles;

    @BeforeEach void setup() {
        useCase = mock(AlertUseCase.class); controller = new AlertRest(useCase, new AlertDtoMapper());
        alert = Alert.builder().build(); alert.setId("a1"); alert.setReporterUserId("user-1"); alert.setOrganizationId("org-1"); alert.setIncidentId("incident-1");
        roles = List.of("CIUDADANO");
        jwt = Jwt.withTokenValue("token").header("alg", "none").claim("uid", "user-1")
                .claim("organization_id", "org-1").claim("tipoEntidad", "BOMBEROS").claim("roles", roles).build();
    }

    @Test @DisplayName("Crear usa cabecera de idempotencia e identidad del token")
    void createsWithTrustedIdentityAndIdempotency() {
        when(useCase.createAlert(any(), eq("token"))).thenAnswer(i -> Mono.just(i.getArgument(0)));
        var request = new CreateAlertRequest(); request.setReporterUserId("forged"); request.setEmergencyType("INCENDIO");
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/alerts")
                .header("Idempotency-Key", " request-key ").header("X-Organization-Id", "forged"));
        var response = controller.createAlert(request, jwt, exchange).block();
        assertEquals(201, response.getStatusCode().value());
        assertEquals("user-1", response.getBody().getAlert().getReporterUserId());
        assertEquals("org-1", response.getBody().getAlert().getOrganizationId());
        verify(useCase).createAlert(argThat(a -> "request-key".equals(a.getIdempotencyKey())), eq("token"));
    }

    @Test @DisplayName("Las consultas REST delegan con la organización del JWT")
    void readsAreDelegatedThroughTheInputPort() {
        when(useCase.getAlerts("user-1", "BOMBEROS", "org-1", roles, "token")).thenReturn(Flux.just(alert));
        when(useCase.getAlertsByUser("user-1", "user-1", "org-1", roles, "token")).thenReturn(Flux.just(alert));
        when(useCase.getAlertsByType("INCENDIO", "user-1", "BOMBEROS", "org-1", roles)).thenReturn(Flux.just(alert));
        when(useCase.getAlertsByStatus("PENDIENTE", "user-1", "BOMBEROS", "org-1", roles)).thenReturn(Flux.just(alert));
        when(useCase.getAlertsByPriority("ALTA", "BOMBEROS", "org-1", roles)).thenReturn(Flux.just(alert));
        when(useCase.countAlertsByStatus("PENDIENTE", "BOMBEROS", "org-1", roles)).thenReturn(Mono.just(2L));
        when(useCase.getAlertById("a1", "user-1", "org-1", roles)).thenReturn(Mono.just(alert));
        when(useCase.getAlertById("missing", "user-1", "org-1", roles)).thenReturn(Mono.empty());
        assertEquals("incident-1", controller.getAlerts(jwt, null).blockFirst().getIncidentId());
        assertEquals("a1", controller.getAlertsByUser("user-1", jwt).blockFirst().getAlert().getId());
        assertEquals("a1", controller.getAlertsByType("INCENDIO", jwt, null).blockFirst().getId());
        assertEquals("a1", controller.getAlertsByStatus("PENDIENTE", jwt, null).blockFirst().getId());
        assertEquals("a1", controller.getAlertsByPriority("ALTA", jwt, null).blockFirst().getId());
        assertEquals(2L, controller.countAlertsByStatus("PENDIENTE", jwt, null).block().getBody());
        assertEquals(200, controller.getAlertById("a1", jwt).block().getStatusCode().value());
        assertEquals(404, controller.getAlertById("missing", jwt).block().getStatusCode().value());
    }

    @Test @DisplayName("Actualización y evidencia se convierten en la frontera REST")
    void mutationsMapRequestsAndResponses() {
        when(useCase.updateAlert(eq("a1"), any(), eq("user-1"), eq("org-1"), eq(roles))).thenReturn(Mono.just(alert));
        when(useCase.cancelAlert("a1", "user-1", "org-1")).thenReturn(Mono.just(alert));
        when(useCase.deleteAlert("a1", "user-1", "org-1", roles)).thenReturn(Mono.empty());
        when(useCase.addEvidence(eq("a1"), eq("user-1"), eq("org-1"), anyList(), eq("token"))).thenReturn(Mono.just(alert));
        var update = new UpdateAlertRequest(); update.setPriority("ALTA");
        assertEquals("a1", controller.updateAlert("a1", update, jwt).block().getBody().getId());
        assertEquals(200, controller.cancelAlert("a1", jwt).block().getStatusCode().value());
        assertEquals(204, controller.deleteAlert("a1", jwt).block().getStatusCode().value());
        var evidence = new EvidenceRequest(); evidence.setType("IMAGE"); evidence.setUrl("https://example.com/photo");
        var request = new AddEvidenceRequest(List.of(evidence));
        assertEquals("a1", controller.addEvidence("a1", jwt, request).block().getBody().getId());
        controller.addEvidenceFromExternal("a1", request, jwt).block();
        verify(useCase, times(2)).addEvidence(eq("a1"), eq("user-1"), eq("org-1"),
                argThat(items -> items.size() == 1 && "IMAGE".equals(items.get(0).getType())), eq("token"));
    }

    @Test @DisplayName("Consulta interna devuelve solo origen y maneja ausencia")
    void internalEndpointUsesThePort() {
        var internal = new AlertInternalRest(useCase);
        when(useCase.getAlertReporterUserId("a1", "org-1")).thenReturn(Mono.just("user-1"));
        when(useCase.getAlertReporterUserId("missing", "org-1")).thenReturn(Mono.empty());
        assertEquals("user-1", internal.findOrigin("a1", jwt).block().getBody().reporterUserId());
        assertEquals(404, internal.findOrigin("missing", jwt).block().getStatusCode().value());
    }

    @Test @DisplayName("El tenant se deriva solo de claims y la identidad usa alternativas")
    void identityClaimFallbacks() {
        assertNull(AlertRest.userId(null)); assertNull(AlertRest.extractOrganizationId(null));
        assertEquals("-", AlertRest.redact(null)); assertEquals("***", AlertRest.redact("user"));
        for (String claim : List.of("tenant_id", "eid", "mid")) {
            Jwt alternate = Jwt.withTokenValue("t").header("alg", "none").claim("user_id", " user-1 ").claim(claim, " org-1 ").build();
            assertEquals("user-1", AlertRest.userId(alternate)); assertEquals("org-1", AlertRest.extractOrganizationId(alternate));
        }
        Jwt noClaims = Jwt.withTokenValue("t").header("alg", "none").claim("other", "value").build();
        assertNull(AlertRest.userId(noClaims)); assertNull(AlertRest.extractOrganizationId(noClaims));
    }
}
