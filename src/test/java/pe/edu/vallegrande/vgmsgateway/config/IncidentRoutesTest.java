package pe.edu.vallegrande.vgmsgateway.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** The public incident and user paths (web panel, mobile app) reach the only ones vg-ms-incidentes 2.94 and vg-ms-users serve. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IncidentRoutesTest {

    private static final HttpServer BACKEND = startBackend();

    private static HttpServer startBackend() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                exchange.getResponseHeaders().add("X-Received", exchange.getRequestMethod() + " " + exchange.getRequestURI());
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void routes(DynamicPropertyRegistry registry) {
        registry.add("GATEWAY_INCIDENTES_URI", () -> "http://localhost:" + BACKEND.getAddress().getPort());
        registry.add("GATEWAY_USERS_URI", () -> "http://localhost:" + BACKEND.getAddress().getPort());
    }

    @AfterAll
    static void stopBackend() {
        BACKEND.stop(0);
    }

    @TestConfiguration
    static class TestDecoder {
        /** The token text is the caller's only role. */
        @Bean
        ReactiveJwtDecoder reactiveJwtDecoder() {
            return token -> Mono.just(Jwt.withTokenValue(token)
                    .header("alg", "RS256")
                    .subject("kc-1")
                    .claim("mid", "muni-1")
                    .claim("eid", "ent-1")
                    .claim("realm_access", Map.of("roles", List.of(token)))
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(300))
                    .build());
        }
    }

    @Autowired
    private Environment env;

    private WebTestClient.ResponseSpec send(String method, String path, String role) {
        return WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + env.getProperty("local.server.port"))
                .build()
                .method(HttpMethod.valueOf(method)).uri(path)
                .header("Authorization", "Bearer " + role)
                .exchange();
    }

    @ParameterizedTest
    @CsvSource({
            "GET,    /api/incidents?page=1,                      /api/v1/incidents?page=1",
            "GET,    /api/incident/i1,                           /api/v1/incidents/i1",
            "GET,    /api/incidents/stats,                       /api/v1/incidents/stats",
            "GET,    /api/incidents/enriched,                    /api/v1/incidents/enriched",
            "GET,    /api/incidents/enriched/i1,                 /api/v1/incidents/enriched/i1",
            "GET,    /api/incidents/i1/linked-alerts,            /api/v1/incidents/i1/linked-alerts",
            "GET,    /api/incidents/alert/a1,                    /api/v1/incidents/alerts/a1",
            "GET,    /api/incidents/alerts/a1,                   /api/v1/incidents/alerts/a1",
            "POST,   /api/incidents/alert/a1/evidence,           /api/v1/incidents/alerts/a1/evidences",
            "POST,   /api/incidents/i1/chat-evidence,            /api/v1/incidents/i1/chat-evidences",
            "GET,    /api/incidents/i1/dispatch/available-units, /api/v1/incidents/i1/dispatches/available-units",
            "POST,   /api/incidents/i1/dispatch,                 /api/v1/incidents/i1/dispatches",
            "POST,   /api/incidents/i1/dispatches,               /api/v1/incidents/i1/dispatches",
            "DELETE, /api/incidents/i1/dispatch/u1,              /api/v1/incidents/i1/dispatches/u1",
            "PATCH,  /api/incidents/i1/dispatch/u1/status,       /api/v1/incidents/i1/dispatches/u1/status",
            "PATCH,  /api/incidents/i1/close,                    /api/v1/incidents/i1/close",
            "GET,    /api/incidents/media/signature,             /api/v1/incidents/media-signatures",
            "GET,    /api/cloudinary/signature,                  /api/v1/incidents/media-signatures"
    })
    void publicPathsReachTheServedOnes(String method, String publicPath, String served) {
        send(method, publicPath, "OPERADOR_ENTIDAD")
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Received", method + " " + served);
    }

    /** CODE6-24: vg-ms-users serves plural resources; the public paths of the web and the app did not change. */
    @ParameterizedTest
    @CsvSource({
            "GET,    /api/auth/profile,                 /api/v1/profiles/me",
            "PUT,    /api/auth/profile,                 /api/v1/profiles/me",
            "DELETE, /api/auth/profile,                 /api/v1/profiles/me",
            "GET,    /api/auth/penalty,                 /api/v1/profiles/me/penalties",
            "GET,    /api/auth/entity/my-entity,        /api/v1/entities/me",
            "GET,    /api/auth/entity/management,       /api/v1/entities/me/management-details",
            "GET,    /api/auth/entity/profile,          /api/v1/entities/profiles/me",
            "GET,    /api/auth/entity/staff?page=0,     /api/v1/entities/staff?page=0",
            "GET,    /api/auth/entity/users,            /api/v1/entities/users",
            "PATCH,  /api/auth/entity/users/status/u1,  /api/v1/entities/users/status/u1"
    })
    void publicUserPathsReachThePluralOnes(String method, String publicPath, String served) {
        send(method, publicPath, "ENTIDAD_ADMIN")
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Received", method + " " + served);
    }

    /** SEC-025: the renamed paths keep the roles of the public ones; they are not a way around them. */
    @ParameterizedTest
    @CsvSource({
            "POST,   /api/incidents/i1/dispatch",
            "POST,   /api/incidents/i1/dispatches",
            "POST,   /api/incident/i1/dispatches",
            "DELETE, /api/incidents/i1/dispatches/u1",
            "PATCH,  /api/incidents/i1/dispatches/u1/status"
    })
    void renamedPathsKeepTheirRoles(String method, String path) {
        send(method, path, "CIUDADANO").expectStatus().isForbidden();
        send(method, path, "ANALISTA").expectStatus().isForbidden();
    }

    @Test
    void citizensReachTheirAlertAndAnalystsCannotAddEvidence() {
        for (String path : List.of("/api/incidents/alert/a1", "/api/incidents/alerts/a1")) {
            send("GET", path, "CIUDADANO").expectStatus().isOk();
        }
        for (String path : List.of("/api/incidents/alert/a1/evidence", "/api/incidents/alerts/a1/evidences")) {
            send("POST", path, "CIUDADANO").expectStatus().isOk();
            send("POST", path, "ANALISTA").expectStatus().isForbidden();
        }
    }

    /** SEC-012: no public path reaches the internal route; paths no service has any more are not routed. */
    @ParameterizedTest
    @CsvSource({"/api/v1/internal-incidents/i1", "/api/internal-incidents/i1", "/api/incidentes/entidades", "/api/catalogos"})
    void internalAndRemovedPathsAreNotRouted(String path) {
        send("GET", path, "SUPER_ADMIN")
                .expectStatus().is4xxClientError()
                .expectHeader().doesNotExist("X-Received");
    }
}
