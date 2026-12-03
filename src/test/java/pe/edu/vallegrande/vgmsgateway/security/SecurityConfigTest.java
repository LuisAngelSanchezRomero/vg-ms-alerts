package pe.edu.vallegrande.vgmsgateway.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Centralized role rules. The Keycloak decoder is replaced by a test one:
 * the Bearer value is the user's role ("SUPER_ADMIN", "CIUDADANO"...).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SecurityConfigTest {

    @TestConfiguration
    static class TestKeycloakConfig {
        private static final java.util.Set<String> SCOPED_ROLES = java.util.Set.of(
                "MUNICIPALIDAD_ADMIN",
                "ENTIDAD_ADMIN",
                "OPERADOR_ENTIDAD",
                "OPERADOR_CENTRAL",
                "OPERADOR",
                "ANALISTA"
        );

        @Bean
        ReactiveJwtDecoder reactiveJwtDecoder() {
            return token -> {
                if (token.startsWith("invalid")) {
                    return Mono.error(new BadJwtException("invalid signature"));
                }
                boolean unscoped = token.startsWith("unscoped.") || token.startsWith("unscoped:");
                String resolvedRole = unscoped ? token.substring("unscoped:".length()) : token;
                Jwt.Builder builder = Jwt.withTokenValue(token)
                        .header("alg", "RS256")
                        .subject("kc-" + resolvedRole)
                        .claim("uid", "usr-" + resolvedRole)
                        .claim("dni", "12345678")
                        .claim("realm_access", Map.of("roles", List.of(resolvedRole)))
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(300));
                if (!unscoped && SCOPED_ROLES.contains(resolvedRole)) {
                    builder.claim("mid", "muni-1").claim("eid", "ent-1");
                }
                return Mono.just(builder.build());
            };
        }
    }

    @Autowired
    private Environment env;

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + env.getProperty("local.server.port"))
                .build();
    }

    private WebTestClient.ResponseSpec get(String path, String role) {
        WebTestClient.RequestHeadersSpec<?> request = client.get().uri(path);
        if (role != null) {
            request = request.header("Authorization", "Bearer " + role);
        }
        return request.exchange();
    }

    @Test
    void queryToken_outsideSse_401() {
        client.get().uri("/api/auth/profile?access_token=SUPER_ADMIN").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void queryToken_onIncidentSse_authenticates() {
        // Without the incidents service running the gateway returns no 2xx; it is enough that it is not 401.
        client.get().uri("/api/incidents/stream?access_token=OPERADOR_ENTIDAD").exchange()
                .expectStatus().value(status -> org.junit.jupiter.api.Assertions.assertNotEquals(401, status));
    }

    @Test
    void sessionGate_anyValidToken_passes() {
        // Session gate of vg-ms-auth: any Keycloak user (even without roles: pending account) must reach it.
        get("/api/auth/session?context=APP", "CIUDADANO").expectStatus()
                .value(status -> org.junit.jupiter.api.Assertions.assertTrue(status != 401 && status != 403, "status " + status));
    }

    @Test
    void sessionGate_withoutToken_401() {
        get("/api/auth/session?context=APP", null).expectStatus().isUnauthorized();
    }

    @Test
    void ownCredential_onlyMunicipalityAdminWithPut() {
        String path = "/api/auth/credentials/me";
        send(HttpMethod.PUT, path, "MUNICIPALIDAD_ADMIN").expectStatus().value(SecurityConfigTest::assertAllowed);
        for (String role : List.of("SUPER_ADMIN", "ENTIDAD_ADMIN", "OPERADOR_ENTIDAD", "ANALISTA", "CIUDADANO")) {
            send(HttpMethod.PUT, path, role).expectStatus().isForbidden();
        }
        send(HttpMethod.POST, path, "MUNICIPALIDAD_ADMIN").expectStatus().isForbidden();
        client.put().uri(path).exchange().expectStatus().isUnauthorized();
    }

    @Test
    void protectedRoute_withoutToken_401() {
        get("/api/auth/profile", null).expectStatus().isUnauthorized();
    }

    @Test
    void invalidToken_401() {
        get("/api/auth/profile", "invalid").expectStatus().isUnauthorized();
    }

    @Test
    void adminUsers_withCitizen_403() {
        get("/api/auth/admin/users", "CIUDADANO").expectStatus().isForbidden();
    }

    @Test
    void adminUsers_platformReader_readsButCannotWrite() {
        get("/api/auth/admin/users", "PLATAFORMA_LECTOR").expectStatus().value(SecurityConfigTest::assertAllowed);
        get("/api/auth/admin/roles", "PLATAFORMA_LECTOR").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/auth/admin/users", "PLATAFORMA_LECTOR").expectStatus().isForbidden();
        send(HttpMethod.PUT, "/api/auth/admin/users/u1", "PLATAFORMA_LECTOR").expectStatus().isForbidden();
        send(HttpMethod.DELETE, "/api/auth/admin/roles/r1", "PLATAFORMA_LECTOR").expectStatus().isForbidden();
        get("/api/auth/admin/users/u1/penalty", "PLATAFORMA_LECTOR").expectStatus().isForbidden();
        get("/api/auth/admin/penalties/history", "PLATAFORMA_LECTOR").expectStatus().isForbidden();
    }

    @Test
    void penalties_withEntityAdmin_403() {
        get("/api/auth/admin/penalties/history", "ENTIDAD_ADMIN").expectStatus().isForbidden();
    }

    @Test
    void entityManagement_withAnalyst_403() {
        get("/api/auth/entity/management", "ANALISTA").expectStatus().isForbidden();
    }

    @Test
    void reporter_closedToEveryStaffRole_403() {
        // SEC-009-A: only vg-ms-incidentes reads a reporter, with its service token and never through the gateway.
        for (String role : new String[]{"SUPER_ADMIN", "ENTIDAD_ADMIN", "OPERADOR_ENTIDAD", "ANALISTA"}) {
            get("/api/auth/entity/reporter/abc", role).expectStatus().isForbidden();
        }
    }

    @Test
    void undeclaredAuthRoute_403() {
        get("/api/auth/unknown-route", "SUPER_ADMIN").expectStatus().isForbidden();
    }

    @Test
    void inventory_withAdmin_200() {
        get("/api/admin/inventory", "SUPER_ADMIN").expectStatus().isOk();
    }

    @Test
    void municipalities_withEntityAdmin_403() {
        get("/api/municipalities", "ENTIDAD_ADMIN").expectStatus().isForbidden();
    }

    @Test
    void publicMunicipality_withoutToken_requiresNoAuth() {
        get("/api/municipalities/public/64b0000000000000000000a1", null).expectStatus()
                .value(s -> org.junit.jupiter.api.Assertions.assertTrue(s != 401 && s != 403, "status " + s));
    }

    @Test
    void inventory_withCitizen_403() {
        get("/api/admin/inventory", "CIUDADANO").expectStatus().isForbidden();
    }

    @Test
    void loginMunicipalityIsPublic() {
        // Own login form; vg-ms-auth checks the password against Keycloak (password grant).
        client.post().uri("/api/auth/login/municipality").exchange().expectStatus().value(SecurityConfigTest::assertAllowed);
    }

    @Test
    void municipalityAdminCanReachMunicipalities() {
        get("/api/municipalities/m1", "MUNICIPALIDAD_ADMIN").expectStatus().value(SecurityConfigTest::assertAllowed);
    }

    @Test
    void analystCannotReachMunicipalities() {
        get("/api/municipalities", "ANALISTA").expectStatus().isForbidden();
    }

    @Test
    void municipalityAdminCanManageStaff() {
        get("/api/auth/entity/users", "MUNICIPALIDAD_ADMIN").expectStatus().value(SecurityConfigTest::assertAllowed);
    }

    private WebTestClient.ResponseSpec send(HttpMethod method, String path, String role) {
        return client.method(method).uri(path).header("Authorization", "Bearer " + role).exchange();
    }

    @Test
    void penalizeAlert_operatorAllowed_analystDenied() {
        send(HttpMethod.POST, "/api/penalties/incidents/i1/alerts/a1", "OPERADOR_ENTIDAD").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/penalties/incidents/i1/alerts/a1", "ANALISTA").expectStatus().isForbidden();
        send(HttpMethod.POST, "/api/penalties/incidents/i1/alerts/a1", "CIUDADANO").expectStatus().isForbidden();
    }

    @Test
    void penaltyHistory_staffAllowed_citizenDenied() {
        get("/api/penalties/history", "ANALISTA").expectStatus().value(SecurityConfigTest::assertAllowed);
        get("/api/penalties/status/u1", "OPERADOR_ENTIDAD").expectStatus().value(SecurityConfigTest::assertAllowed);
        get("/api/penalties/history", "CIUDADANO").expectStatus().isForbidden();
    }

    @Test
    void internalPenalties_neverExposed() {
        get("/api/penalties/users/u1", "SUPER_ADMIN").expectStatus().isForbidden();
        get("/api/penalties/users/u1/validate-access", "SUPER_ADMIN").expectStatus().isForbidden();
    }

    @Test
    void liftPenalty_municipalityAllowed_entityDenied_manualOnlySuperAdmin() {
        send(HttpMethod.DELETE, "/api/auth/admin/users/u1/penalty", "MUNICIPALIDAD_ADMIN").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.PUT, "/api/auth/admin/users/u1/penalty", "MUNICIPALIDAD_ADMIN").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.DELETE, "/api/auth/admin/users/u1/penalty", "ENTIDAD_ADMIN").expectStatus().isForbidden();
        send(HttpMethod.POST, "/api/auth/admin/users/u1/penalty", "MUNICIPALIDAD_ADMIN").expectStatus().isForbidden();
    }

    @Test
    void incidentsList_staffAllowed_citizenDenied() {
        get("/api/incidents", "OPERADOR_ENTIDAD").expectStatus().value(SecurityConfigTest::assertAllowed);
        get("/api/incidents", "ANALISTA").expectStatus().value(SecurityConfigTest::assertAllowed);
        get("/api/incidents", "CIUDADANO").expectStatus().isForbidden();
    }

    @Test
    void incidentSseStream_staffAllowed_citizenDenied() {
        get("/api/incidents/stream", "OPERADOR_ENTIDAD").expectStatus().value(SecurityConfigTest::assertAllowed);
        get("/api/incidents/stream", "CIUDADANO").expectStatus().isForbidden();
    }

    @Test
    void incidentStats_staffAllowed_citizenDenied() {
        get("/api/incidents/stats", "ANALISTA").expectStatus().value(SecurityConfigTest::assertAllowed);
        get("/api/incidents/stats", "CIUDADANO").expectStatus().isForbidden();
    }

    @Test
    void incidentAlert_citizenAllowed() {
        get("/api/incidents/alert/a1", "CIUDADANO").expectStatus().value(SecurityConfigTest::assertAllowed);
    }

    @Test
    void cloudinarySignature_citizenAllowed() {
        get("/api/cloudinary/signature", "CIUDADANO").expectStatus().value(SecurityConfigTest::assertAllowed);
    }

    @Test
    void incidentMutations_operatorAllowed_analystCitizenDenied() {
        send(HttpMethod.POST, "/api/incidents/i1/take", "OPERADOR_ENTIDAD").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/incidents/i1/take", "ANALISTA").expectStatus().isForbidden();
        send(HttpMethod.POST, "/api/incidents/i1/take", "CIUDADANO").expectStatus().isForbidden();
    }

    @Test
    void scopedRoleWithoutOrganizationScope_403() {
        get("/api/incidents", "unscoped.OPERADOR_ENTIDAD").expectStatus().isForbidden();
        get("/api/incidents", "unscoped.ANALISTA").expectStatus().isForbidden();
        get("/api/municipalities/m1", "unscoped.MUNICIPALIDAD_ADMIN").expectStatus().isForbidden();
        get("/api/entity-chat/rooms", "unscoped.ENTIDAD_ADMIN").expectStatus().isForbidden();
    }

    @Test
    void notifications_analystReadOnly_mutationsForbidden() {
        get("/api/v1/notifications", "ANALISTA").expectStatus().value(SecurityConfigTest::assertAllowed);
        get("/api/v1/notifications/stream", "ANALISTA").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/v1/notifications", "ANALISTA").expectStatus().isForbidden();
        send(HttpMethod.PATCH, "/api/v1/notifications/n1/read", "ANALISTA").expectStatus().isForbidden();
        send(HttpMethod.PATCH, "/api/v1/notifications/read-all", "ANALISTA").expectStatus().isForbidden();
        send(HttpMethod.POST, "/api/v1/notifications", "OPERADOR_ENTIDAD").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/v1/notifications", "CIUDADANO").expectStatus().isForbidden();
        send(HttpMethod.PATCH, "/api/v1/notifications/n1/read", "CIUDADANO").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/v1/notifications/devices", "CIUDADANO").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.DELETE, "/api/v1/notifications/devices/ExponentPushToken[abc]", "CIUDADANO").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/v1/notifications/devices", "ANALISTA").expectStatus().isForbidden();
        get("/api/v1/resources", "OPERADOR_ENTIDAD").expectStatus().value(SecurityConfigTest::assertAllowed);
        get("/api/v1/resources", "CIUDADANO").expectStatus().isForbidden();
        get("/api/maintenance-orders", "CIUDADANO").expectStatus().isForbidden();
    }

    @Test
    void entityChat_analystReadOnly_mutationsForbidden() {
        get("/api/entity-chat/rooms", "ANALISTA").expectStatus().value(SecurityConfigTest::assertAllowed);
        get("/api/entity-chat/messages/room/r1", "ANALISTA").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/entity-chat/messages", "ANALISTA").expectStatus().isForbidden();
        send(HttpMethod.PATCH, "/api/entity-chat/messages/m1/read", "ANALISTA").expectStatus().isForbidden();
        send(HttpMethod.POST, "/api/entity-chat/messages", "OPERADOR_ENTIDAD").expectStatus().value(SecurityConfigTest::assertAllowed);
        get("/api/incidents/i1/chat/tactical", "CIUDADANO").expectStatus().isForbidden();
        get("/api/incidents/i1/chat/tactical", "ANALISTA").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/incidents/i1/chat/tactical", "ANALISTA").expectStatus().isForbidden();
        get("/api/incidents/i1/chat", "CIUDADANO").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/incidents/i1/chat", "CIUDADANO").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/incidents/i1/chat", "ANALISTA").expectStatus().isForbidden();
        get("/api/v1/entity-chats/rooms", "ANALISTA").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/v1/entity-chats/messages", "ANALISTA").expectStatus().isForbidden();
        get("/api/v1/incidents/i1/chats/tactical", "CIUDADANO").expectStatus().isForbidden();
        get("/api/v1/incidents/i1/chats", "CIUDADANO").expectStatus().value(SecurityConfigTest::assertAllowed);
        send(HttpMethod.POST, "/api/v1/incidents/i1/chats", "ANALISTA").expectStatus().isForbidden();
    }

    @Test
    void internalEndpoints_deniedForAll() {
        get("/internal/health", "SUPER_ADMIN").expectStatus().isForbidden();
        get("/api/incidents/internal/sync", "SUPER_ADMIN").expectStatus().isForbidden();
        get("/api/incidents/i1/scope", "SUPER_ADMIN").expectStatus().isForbidden();
        get("/api/incident/i1/scope", "SUPER_ADMIN").expectStatus().isForbidden();
    }

    @Test
    void unmappedNonApiPath_deniedByDefault() {
        get("/random-unmapped-path", "SUPER_ADMIN").expectStatus().isForbidden();
        get("/random-unmapped-path", null).expectStatus().isUnauthorized();
    }

    /** The target service is not running in the test: it is enough that the gateway does not return 401/403. */
    private static void assertAllowed(int status) {
        org.junit.jupiter.api.Assertions.assertTrue(status != 401 && status != 403, "status " + status);
    }
}
