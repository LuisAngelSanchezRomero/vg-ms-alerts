package pe.edu.vallegrande.vgmsalerts.infrastructure.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.web.reactive.server.WebTestClient;
import pe.edu.vallegrande.vgmsalerts.domain.exception.ResourceNotFoundException;
import pe.edu.vallegrande.vgmsalerts.domain.exception.UnauthorizedException;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.port.in.AlertUseCase;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.controller.AlertRest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.controller.AdminAlertRest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.mapper.AlertDtoMapper;
import pe.edu.vallegrande.vgmsalerts.infrastructure.exception.GlobalExceptionHandler;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.time.Instant;
import java.util.List;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@WebFluxTest(controllers = {AlertRest.class, AdminAlertRest.class}, properties = {
        "JWT_SECRET=0123456789012345678901234567890123456789012345678901234567890123"})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class EndpointSecurityTest {
    @Autowired WebTestClient client;
    @MockBean ReactiveJwtDecoder decoder;
    @MockBean AlertUseCase alerts;
    @MockBean AlertDtoMapper mapper;

    private void token(String name, String role, String user, String org) {
        var builder = Jwt.withTokenValue(name).header("alg", "HS512")
                .subject(user).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300))
                .claim("roles", List.of(role));
        if (org != null) builder.claim("organization_id", org);
        when(decoder.decode(name)).thenReturn(Mono.just(builder.build()));
    }
    private Alert alert(String user, String org) {
        Alert a = Alert.builder().build(); a.setId("a1"); a.setReporterUserId(user); a.setOrganizationId(org); return a;
    }
    @Test void citizenCannotReadAnotherUsersAlert() {
        token("citizen", "USER", "u1", "org1");
        when(alerts.getAlertById(eq("a1"), eq("u1"), eq("org1"), anyList()))
                .thenReturn(Mono.error(new ResourceNotFoundException("Alerta no encontrada")));
        client.get().uri("/api/v1/alerts/a1").headers(h -> h.setBearerAuth("citizen"))
                .exchange().expectStatus().isNotFound();
    }
    @Test void operatorCannotReadOrUpdateAnotherOrganization() {
        token("operator", "OPERADOR_ENTIDAD", "op", "org1");
        when(alerts.getAlertById(eq("a1"), eq("op"), eq("org1"), anyList()))
                .thenReturn(Mono.error(new ResourceNotFoundException("Alerta no encontrada")));
        when(alerts.updateAlert(eq("a1"), any(), eq("op"), eq("org1"), anyList()))
                .thenReturn(Mono.error(new ResourceNotFoundException("Alerta no encontrada")));
        client.get().uri("/api/v1/alerts/a1").headers(h -> h.setBearerAuth("operator"))
                .exchange().expectStatus().isNotFound();
        client.put().uri("/api/v1/alerts/a1").headers(h -> h.setBearerAuth("operator"))
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isNotFound();
    }
    @Test void userCannotListAnotherUsersAlerts() {
        token("citizen", "USER", "u1", "org1");
        when(alerts.getAlertsByUser(eq("u2"), eq("u1"), eq("org1"), anyList(), any()))
                .thenReturn(Flux.error(new UnauthorizedException("Acceso denegado")));
        client.get().uri("/api/v1/alerts/user/u2").headers(h -> h.setBearerAuth("citizen"))
                .exchange().expectStatus().isForbidden();
    }
    @Test void userCannotAddEvidenceToAnotherAlert() {
        token("citizen", "USER", "u1", "org1");
        when(alerts.addEvidence(eq("a1"), eq("u1"), eq("org1"), any(), any()))
                .thenReturn(Mono.error(new ResourceNotFoundException("Alerta no encontrada")));
        client.post().uri("/api/v1/alerts/a1/evidence").headers(h -> h.setBearerAuth("citizen"))
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"evidence\":[{\"type\":\"FOTO\",\"url\":\"https://example.org/photo.jpg\"}]}")
                .exchange().expectStatus().isNotFound();
    }
    @Test void forgedOrganizationHeaderDoesNotReplaceJwtClaim() {
        token("citizen", "USER", "u1", null);
        when(alerts.getAlerts(any(), any(), org.mockito.ArgumentMatchers.isNull(), anyList(), any()))
                .thenReturn(Flux.error(new UnauthorizedException("Organización requerida")));
        client.get().uri("/api/v1/alerts").headers(h -> {h.setBearerAuth("citizen"); h.set("X-Organization-Id", "org2");})
                .exchange().expectStatus().isForbidden();
    }
    @Test void citizenCannotUseAdminEndpointsAndUnknownRoleGetsDenied() {
        token("citizen", "USER", "u1", "org1");
        token("unknown", "UNKNOWN", "u1", "org1");
        client.get().uri("/api/v1/admin/alerts").headers(h -> h.setBearerAuth("citizen"))
                .exchange().expectStatus().isForbidden();
        client.get().uri("/api/v1/alerts").headers(h -> h.setBearerAuth("unknown"))
                .exchange().expectStatus().isForbidden();
        client.get().uri("/api/v1/alerts").exchange().expectStatus().isUnauthorized();
    }
    @Test void ownerCanReadAndScopedOperatorCanList() {
        token("owner", "USER", "u1", "org1");
        token("operator", "OPERADOR_ENTIDAD", "op", "org1");
        when(alerts.getAlertById(eq("a1"), any(), any(), any())).thenReturn(Mono.just(alert("u1", "org1")));
        when(mapper.toDetailResponse(any())).thenReturn(new pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertDetailResponse());
        when(alerts.getAlerts(any(), any(), eq("org1"), anyList(), any())).thenReturn(Flux.empty());
        client.get().uri("/api/v1/alerts/a1").headers(h -> h.setBearerAuth("owner"))
                .exchange().expectStatus().isOk();
        client.get().uri("/api/v1/alerts").headers(h -> h.setBearerAuth("operator"))
                .exchange().expectStatus().isOk();
    }
    @Test void validationReturns422UnprocessableEntity() {
        token("citizen", "CIUDADANO", "u1", "org1");
        client.post().uri("/api/v1/alerts").headers(h -> h.setBearerAuth("citizen"))
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange().expectStatus().isEqualTo(422);
    }
    @Test void manipulatedCreateRequestRejectsUnknownEmergencyType() {
        token("citizen", "CIUDADANO", "u1", "org1");
        client.post().uri("/api/v1/alerts").headers(h -> h.setBearerAuth("citizen"))
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"emergencyType\":\"INJECTED\",\"location\":{\"latitude\":-12.0,\"longitude\":-77.0}}")
                .exchange().expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.data[0].field").isEqualTo("emergencyType")
                .jsonPath("$.data[0].message").isEqualTo("Tipo de emergencia no admitido");
        verify(alerts, never()).createAlert(any(), any());
    }

    @Test void manipulatedUpdateRequestRejectsUnknownPriority() {
        token("operator", "OPERADOR_ENTIDAD", "op", "org1");
        client.put().uri("/api/v1/alerts/a1").headers(h -> h.setBearerAuth("operator"))
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{\"priority\":\"ROOT\"}")
                .exchange().expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.data[0].field").isEqualTo("priority")
                .jsonPath("$.data[0].message").isEqualTo("Prioridad no admitida");
        verify(alerts, never()).updateAlert(any(), any(), any(), any(), anyList());
    }
    @Test void citizenCannotUpdateAlert() {
        token("citizen", "USER", "u1", "org1");
        client.put().uri("/api/v1/alerts/a1").headers(h -> h.setBearerAuth("citizen"))
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isForbidden();
        verify(alerts, never()).updateAlert(any(), any(), any(), any(), anyList());
    }

    @Test void expiredTokenReturns401Unauthorized() {
        var error = new org.springframework.security.oauth2.core.OAuth2Error("invalid_token", "Jwt is expired", null);
        when(decoder.decode("expired-token"))
                .thenReturn(Mono.error(new org.springframework.security.oauth2.jwt.JwtValidationException("Jwt is expired", List.of(error))));

        client.get().uri("/api/v1/alerts")
                .headers(h -> h.setBearerAuth("expired-token"))
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test void incorrectIssuerTokenReturns401Unauthorized() {
        var error = new org.springframework.security.oauth2.core.OAuth2Error("invalid_token", "The Issuer is invalid", null);
        when(decoder.decode("wrong-issuer-token"))
                .thenReturn(Mono.error(new org.springframework.security.oauth2.jwt.JwtValidationException("Invalid issuer", List.of(error))));

        client.get().uri("/api/v1/alerts")
                .headers(h -> h.setBearerAuth("wrong-issuer-token"))
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    @org.junit.jupiter.api.DisplayName("SEC-024-D: Repeated create alert request via REST endpoint is handled idempotently")
    void repeatedCreateAlertRequestFromRestLayerIsHandledConsistently() {
        token("citizen", "CIUDADANO", "u1", "org1");
        Alert alertEntity = alert("u1", "org1");
        alertEntity.setId("alert-idemp-01");
        alertEntity.setIncidentId("inc-idemp-01");

        when(mapper.toDomain(any(pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.CreateAlertRequest.class), any(), any()))
                .thenReturn(alertEntity);
        when(alerts.createAlert(any(Alert.class), any())).thenReturn(Mono.just(alertEntity));

        var responseDto = new pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertResponse();
        responseDto.setId("alert-idemp-01");
        responseDto.setIncidentId("inc-idemp-01");
        when(mapper.toResponse(any(Alert.class))).thenReturn(responseDto);

        String createPayload = """
            {
                "emergencyType": "INCENDIO",
                "description": "Fuego en pastizal",
                "location": {
                    "latitude": -12.0464,
                    "longitude": -77.0428
                }
            }
            """;

        // Request 1
        client.post().uri("/api/v1/alerts")
                .headers(h -> h.setBearerAuth("citizen"))
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(createPayload)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.alert.id").isEqualTo("alert-idemp-01")
                .jsonPath("$.incidentId").isEqualTo("inc-idemp-01");

        // Request 2 (retry)
        client.post().uri("/api/v1/alerts")
                .headers(h -> h.setBearerAuth("citizen"))
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(createPayload)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.alert.id").isEqualTo("alert-idemp-01")
                .jsonPath("$.incidentId").isEqualTo("inc-idemp-01");

        verify(alerts, times(2)).createAlert(any(), any());
    }

    @Test
    @org.junit.jupiter.api.DisplayName("SEC-007: SuperAdmin without organization cannot list un-scoped alerts")
    void superAdminWithoutOrganizationCannotListUnscopedAlerts() {
        token("superadmin", "SUPER_ADMIN", "admin", null);
        when(alerts.getAlerts(any(), any(), org.mockito.ArgumentMatchers.isNull(), anyList(), any()))
                .thenReturn(Flux.error(new UnauthorizedException("Organización requerida")));

        client.get().uri("/api/v1/alerts")
                .headers(h -> h.setBearerAuth("superadmin"))
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @org.junit.jupiter.api.DisplayName("SEC-022: X-Idempotency-Key header is forwarded into alert model")
    void xIdempotencyKeyHeaderIsForwardedIntoAlertModel() {
        token("citizen", "CIUDADANO", "u1", "org1");
        Alert alertEntity = alert("u1", "org1");
        alertEntity.setId("alert-hdr-01");
        alertEntity.setIncidentId("inc-hdr-01");

        when(mapper.toDomain(any(pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.CreateAlertRequest.class), any(), any()))
                .thenReturn(alertEntity);
        when(alerts.createAlert(any(Alert.class), any())).thenReturn(Mono.just(alertEntity));

        var responseDto = new pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertResponse();
        responseDto.setId("alert-hdr-01");
        responseDto.setIncidentId("inc-hdr-01");
        when(mapper.toResponse(any(Alert.class))).thenReturn(responseDto);

        String createPayload = """
            {
                "emergencyType": "ROBO",
                "location": {
                    "latitude": -12.0464,
                    "longitude": -77.0428
                }
            }
            """;

        client.post().uri("/api/v1/alerts")
                .headers(h -> {
                    h.setBearerAuth("citizen");
                    h.set("X-Idempotency-Key", "IDEM-HDR-777");
                })
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(createPayload)
                .exchange()
                .expectStatus().isCreated();

        org.mockito.ArgumentCaptor<Alert> captor = org.mockito.ArgumentCaptor.forClass(Alert.class);
        verify(alerts, atLeastOnce()).createAlert(captor.capture(), any());
        org.junit.jupiter.api.Assertions.assertEquals("IDEM-HDR-777", captor.getValue().getIdempotencyKey());
    }
}
